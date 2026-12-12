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
    val synced: Boolean = false,
)

data class AddResult(val added: Int, val alreadyThere: Int, val overLimit: Int)

interface YouTubeLibrary {
    fun status(profile: ProfileId): Flow<YouTubeStatus>
    fun videos(profile: ProfileId): Flow<List<YouTubeVideo>?>
    fun channels(profile: ProfileId): Flow<List<ChannelInfo>>
    suspend fun refresh(profile: ProfileId, maxAgeMs: Long = YOUTUBE_MAX_AGE_MS): YouTubeStatus
    suspend fun refreshAll(maxAgeMs: Long): YouTubeStatus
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
    accountChannels: Flow<Map<String, List<String>>> = flowOf(emptyMap()),
    private val setAccountChannels: suspend (ProfileId, List<String>) -> Unit = { _, _ -> },
) : YouTubeLibrary {
    private val refreshLock = Mutex()
    private val listed: Flow<Map<String, List<String>>> = combine(channels, accountChannels, ::mergeChannelLists)

    override fun status(profile: ProfileId): Flow<YouTubeStatus> =
        idsOf(profile).flatMapLatest { ids ->
            if (ids.isEmpty()) flowOf(YouTubeStatus.NotSetUp) else dao.observeChannels(ids).map { youtubeStatusOf(ids, it) }
        }.distinctUntilChanged().flowOn(io)

    private fun idsOf(profile: ProfileId): Flow<List<String>> =
        listed.map { it[profile.value].orEmpty() }.distinctUntilChanged()

    private fun manualIdsOf(profile: ProfileId): Flow<Set<String>> =
        channels.map { it[profile.value].orEmpty().toSet() }.distinctUntilChanged()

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
        combine(idsOf(profile), manualIdsOf(profile), ::Pair).flatMapLatest { (ids, manual) ->
            if (ids.isEmpty()) {
                flowOf(emptyList())
            } else {
                dao.observeChannels(ids).map { rows ->
                    val byId = rows.associateBy { it.channelId }
                    ids.map { id -> byId[id].toInfo(id, synced = id !in manual) }
                }
            }
        }.distinctUntilChanged().flowOn(io)

    override suspend fun refresh(profile: ProfileId, maxAgeMs: Long): YouTubeStatus =
        refreshIds(maxAgeMs) { it[profile.value].orEmpty() }

    override suspend fun refreshAll(maxAgeMs: Long): YouTubeStatus =
        refreshIds(maxAgeMs) { it.values.flatten().distinct() }

    private suspend fun refreshIds(maxAgeMs: Long, select: (Map<String, List<String>>) -> List<String>): YouTubeStatus =
        refreshLock.withLock {
            withContext(io) {
                refreshLocked(select(listed.first()), maxAgeMs)
                val ids = select(listed.first())
                youtubeStatusOf(ids, dao.channels(ids))
            }
        }

    private suspend fun refreshLocked(ids: List<String>, maxAgeMs: Long) {
        if (ids.isEmpty()) {
            prune()
            return
        }
        val now = clock()
        val known = dao.channels(ids).associateBy { it.channelId }
        val stale = ids.filter { id -> known[id]?.lastAttemptAt.let { it == null || now - it >= maxAgeMs } }
        val gate = Semaphore(parallelism)
        coroutineScope { stale.map { id -> async { gate.withPermit { fetch(id) } } }.awaitAll() }
        prune()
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

    private suspend fun prune() {
        dao.pruneExcept(listed.first().values.flatten().distinct())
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

    suspend fun replaceAccountChannels(profile: ProfileId, seeds: List<ChannelSeed>) {
        val kept = syncedThatFit(channels.first()[profile.value].orEmpty(), seeds)
        setAccountChannels(profile, kept.map { it.id.value })
        dao.seedTitles(kept.filter { it.title != null }.map { YouTubeChannelEntity(it.id.value, it.title, null, null, false) })
        pruneUnlisted()
        scope.launch { refreshQuietly(profile) }
    }

    override suspend fun removeChannel(profile: ProfileId, id: ChannelId) {
        updateChannels(profile) { it - id.value }
        prune()
    }

    override suspend fun pruneUnlisted() {
        refreshLock.withLock { withContext(io) { prune() } }
    }
}

private fun YouTubeVideoRow.toVideo() = YouTubeVideo(videoId, ChannelId(channelId), channelTitle, title, publishedAt)

private fun YouTubeChannelEntity?.toInfo(id: String, synced: Boolean) =
    ChannelInfo(ChannelId(id), this?.title, this?.lastAttemptAt, this?.lastSuccessAt, this?.failing ?: false, synced)

internal fun syncedThatFit(manual: List<String>, seeds: List<ChannelSeed>): List<ChannelSeed> {
    val manualIds = manual.toHashSet()
    var room = MAX_CHANNELS - manualIds.size
    return seeds.distinctBy { it.id }.filter { seed ->
        when {
            seed.id.value in manualIds -> true
            room > 0 -> { room--; true }
            else -> false
        }
    }
}

internal fun mergeChannelLists(manual: Map<String, List<String>>, account: Map<String, List<String>>): Map<String, List<String>> =
    (manual.keys + account.keys).associateWith { profile ->
        (manual[profile].orEmpty() + account[profile].orEmpty()).distinct().take(MAX_CHANNELS)
    }.filterValues { it.isNotEmpty() }

internal fun youtubeStatusOf(ids: List<String>, rows: List<YouTubeChannelEntity>): YouTubeStatus {
    if (ids.isEmpty()) return YouTubeStatus.NotSetUp
    val listed = rows.filter { it.channelId in ids }
    if (listed.none { it.lastAttemptAt != null }) return YouTubeStatus.Loading
    val failing = listed.count { it.failing }
    return if (failing >= ids.size) YouTubeStatus.Unreachable else YouTubeStatus.Ready(failing)
}
