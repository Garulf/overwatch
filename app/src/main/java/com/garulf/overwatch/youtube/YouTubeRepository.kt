package com.garulf.overwatch.youtube

import android.util.Log
import com.garulf.overwatch.data.YouTubeChannelEntity
import com.garulf.overwatch.data.YouTubeDao
import com.garulf.overwatch.data.YouTubeVideoEntity
import com.garulf.overwatch.data.YouTubeVideoRow
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.io.IOException

const val YOUTUBE_MAX_AGE_MS = 30 * 60_000L

sealed interface YouTubeStatus {
    data object Loading : YouTubeStatus
    data object NotSetUp : YouTubeStatus
    data class Ready(val failing: Int) : YouTubeStatus
    data object Unreachable : YouTubeStatus
}

data class ChannelInfo(
    val id: ChannelId,
    val title: String?,
    val lastAttemptAt: Long?,
    val lastSuccessAt: Long?,
    val failing: Boolean,
)

data class AddResult(val added: Int, val alreadyThere: Int, val overLimit: Int)

interface YouTubeLibrary {
    val status: StateFlow<YouTubeStatus>
    fun videos(profile: ProfileId): Flow<List<YouTubeVideo>?>
    fun channels(profile: ProfileId): Flow<List<ChannelInfo>>
    suspend fun refresh(profile: ProfileId, maxAgeMs: Long = YOUTUBE_MAX_AGE_MS)
    suspend fun addChannels(profile: ProfileId, seeds: List<ChannelSeed>): AddResult
    suspend fun removeChannel(profile: ProfileId, id: ChannelId)
    suspend fun pruneUnlisted()
}

private const val TAG = "YouTubeRepository"

@OptIn(ExperimentalCoroutinesApi::class)
class YouTubeRepository(
    private val channels: Flow<Map<String, List<String>>>,
    private val updateChannels: suspend (ProfileId, (List<String>) -> List<String>) -> Unit,
    private val api: YouTubeFeedApi,
    private val dao: YouTubeDao,
    private val clock: () -> Long,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val parallelism: Int = 4,
) : YouTubeLibrary {
    private val mutableStatus = MutableStateFlow<YouTubeStatus>(YouTubeStatus.Loading)
    override val status: StateFlow<YouTubeStatus> = mutableStatus

    private val refreshLock = Mutex()

    init {
        scope.launch {
            try {
                channels.collect { lists -> onLists(lists) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.d(TAG, "Could not watch the YouTube channels (${e::class.java.simpleName})")
            }
        }
    }

    private suspend fun onLists(lists: Map<String, List<String>>) {
        val ids = lists.values.flatten().distinct()
        val unattempted = ids.isNotEmpty() && withContext(io) { hasUnattempted(ids) }
        mutableStatus.update { state ->
            when {
                ids.isEmpty() -> YouTubeStatus.NotSetUp
                state is YouTubeStatus.NotSetUp -> YouTubeStatus.Loading
                unattempted && state !is YouTubeStatus.Loading -> YouTubeStatus.Loading
                else -> state
            }
        }
    }

    private suspend fun hasUnattempted(ids: List<String>): Boolean {
        val attempted = dao.channels(ids).filter { it.lastAttemptAt != null }.mapTo(HashSet()) { it.channelId }
        return ids.any { it !in attempted }
    }

    private fun idsOf(profile: ProfileId): Flow<List<String>> =
        channels.map { it[profile.value].orEmpty() }.distinctUntilChanged()

    override fun videos(profile: ProfileId): Flow<List<YouTubeVideo>?> =
        idsOf(profile).flatMapLatest { ids ->
            if (ids.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(dao.observeChannels(ids), dao.observeVideos(ids)) { rows, videos ->
                    if (rows.none { it.lastSuccessAt != null }) null else videos.map { it.toVideo() }
                }
            }
        }.distinctUntilChanged().flowOn(io)

    override fun channels(profile: ProfileId): Flow<List<ChannelInfo>> =
        idsOf(profile).flatMapLatest { ids ->
            if (ids.isEmpty()) {
                flowOf(emptyList())
            } else {
                dao.observeChannels(ids).map { rows ->
                    val byId = rows.associateBy { it.channelId }
                    ids.map { id -> byId[id].toInfo(id) }
                }
            }
        }.distinctUntilChanged().flowOn(io)

    override suspend fun refresh(profile: ProfileId, maxAgeMs: Long) {
        refreshLock.withLock {
            withContext(io) { refreshLocked(profile, maxAgeMs) }
        }
    }

    private suspend fun refreshLocked(profile: ProfileId, maxAgeMs: Long) {
        val ids = channels.first()[profile.value].orEmpty()
        if (ids.isEmpty()) {
            mutableStatus.value = YouTubeStatus.NotSetUp
            prune()
            return
        }
        val now = clock()
        val known = dao.channels(ids).associateBy { it.channelId }
        val stale = ids.filter { id -> known[id]?.lastAttemptAt.let { it == null || now - it >= maxAgeMs } }
        val gate = Semaphore(parallelism)
        coroutineScope { stale.map { id -> async { gate.withPermit { fetch(id) } } }.awaitAll() }
        prune()
        mutableStatus.value = derivedStatus(channels.first()[profile.value].orEmpty())
    }

    private suspend fun fetch(id: String) {
        try {
            val feed = api.uploads(ChannelId(id))
            val videos = feed.videos.map { YouTubeVideoEntity(it.videoId, id, it.title, it.publishedAt) }
            dao.replaceVideos(id, feed.title, videos, clock())
        } catch (e: IOException) {
            Log.d(TAG, "Could not update a YouTube channel (${e::class.java.simpleName})")
            dao.markFailed(id, clock())
        }
    }

    private suspend fun derivedStatus(ids: List<String>): YouTubeStatus {
        if (ids.isEmpty()) return YouTubeStatus.NotSetUp
        val failing = dao.channels(ids).count { it.failing }
        return if (failing == ids.size) YouTubeStatus.Unreachable else YouTubeStatus.Ready(failing)
    }

    private suspend fun prune() {
        dao.pruneExcept(channels.first().values.flatten().distinct())
    }

    override suspend fun addChannels(profile: ProfileId, seeds: List<ChannelSeed>): AddResult {
        var added = emptyList<ChannelSeed>()
        var alreadyThere = 0
        var overLimit = 0
        updateChannels(profile) { current ->
            val list = current.toMutableList()
            val present = current.toHashSet()
            val accepted = mutableListOf<ChannelSeed>()
            var duplicates = 0
            var skipped = 0
            for (seed in seeds) {
                when {
                    seed.id.value in present -> duplicates++
                    list.size >= MAX_CHANNELS -> skipped++
                    else -> { list += seed.id.value; present += seed.id.value; accepted += seed }
                }
            }
            added = accepted
            alreadyThere = duplicates
            overLimit = skipped
            list
        }
        dao.seedTitles(added.filter { it.title != null }.map { YouTubeChannelEntity(it.id.value, it.title, null, null, false) })
        scope.launch { refreshQuietly(profile) }
        return AddResult(added.size, alreadyThere, overLimit)
    }

    private suspend fun refreshQuietly(profile: ProfileId) {
        try {
            refresh(profile)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.d(TAG, "Could not refresh YouTube after adding channels (${e::class.java.simpleName})")
        }
    }

    override suspend fun removeChannel(profile: ProfileId, id: ChannelId) {
        updateChannels(profile) { it - id.value }
        prune()
        mutableStatus.value = derivedStatus(channels.first()[profile.value].orEmpty())
    }

    override suspend fun pruneUnlisted() {
        refreshLock.withLock { withContext(io) { prune() } }
    }
}

private fun YouTubeVideoRow.toVideo() = YouTubeVideo(videoId, ChannelId(channelId), channelTitle, title, publishedAt)

private fun YouTubeChannelEntity?.toInfo(id: String) =
    ChannelInfo(ChannelId(id), this?.title, this?.lastAttemptAt, this?.lastSuccessAt, this?.failing ?: false)
