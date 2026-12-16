package com.garulf.overwatch.youtube.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.ui.STOP_SHARING_AFTER_MS
import com.garulf.overwatch.ui.TransientMessage
import com.garulf.overwatch.ui.formatStatDate
import com.garulf.overwatch.youtube.VideoFilter
import com.garulf.overwatch.youtube.YouTubeLibrary
import com.garulf.overwatch.youtube.YouTubeRecommendations
import com.garulf.overwatch.youtube.YouTubeStatus
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.filterVideos
import com.garulf.overwatch.youtube.history.HistoryEntry
import com.garulf.overwatch.youtube.history.HistoryState
import com.garulf.overwatch.youtube.play.VideoLaunch
import com.garulf.overwatch.youtube.play.VideoLauncher
import com.garulf.overwatch.youtube.play.YOUTUBE_NOT_INSTALLED_MESSAGE
import com.garulf.overwatch.youtube.videoFilterCounts
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "YouTubeViewModel"

const val YOUTUBE_LOADING = "Getting new uploads..."
const val YOUTUBE_UNREACHABLE = "Couldn't reach YouTube."
const val YOUTUBE_OPEN_FAILED_MESSAGE = "Couldn't open this video."
const val YOUTUBE_NO_UPLOADS = "No uploads from your channels yet."

enum class YouTubeSection(val label: String) {
    CONTINUE("Continue Watching"),
    RECOMMENDED("Recommended"),
    SUBSCRIPTIONS("Subscriptions"),
    HISTORY("History"),
}

data class VideoCardUi(
    val video: YouTubeVideo,
    val dateLabel: String,
    val resumeAtMs: Long = 0,
    val progress: Float = 0f,
)

data class YouTubeUiState(
    val cards: List<VideoCardUi>?,
    val filter: VideoFilter,
    val counts: Map<VideoFilter, Int>,
    val status: YouTubeStatus,
    val channelCount: Int,
    val note: String?,
    val message: String?,
    val section: YouTubeSection = YouTubeSection.SUBSCRIPTIONS,
) {
    val subscriptions get() = section == YouTubeSection.SUBSCRIPTIONS
    val needsSetup get() = if (subscriptions) {
        status == YouTubeStatus.NotSetUp && filter != VideoFilter.APP
    } else cards?.isEmpty() == true && note != null

    val filters get() = when {
        VideoFilter.APP !in counts -> listOf(VideoFilter.ALL, VideoFilter.WEEK)
        status == YouTubeStatus.NotSetUp -> listOf(VideoFilter.APP)
        else -> VideoFilter.entries
    }
}

internal fun YouTubeVideo.withUploadChannel(uploads: Map<String, YouTubeVideo>): YouTubeVideo {
    if (!channelTitle.isNullOrBlank()) return this
    val upload = uploads[videoId] ?: return this
    return copy(channelId = upload.channelId, channelTitle = upload.channelTitle)
}

private class Listing(
    val section: YouTubeSection,
    val cards: List<VideoCardUi>?,
    val filter: VideoFilter = VideoFilter.ALL,
    val counts: Map<VideoFilter, Int> = emptyMap(),
    val note: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class YouTubeViewModel(
    private val profile: ProfileId,
    private val library: YouTubeLibrary,
    private val launcher: VideoLauncher,
    now: () -> Instant = Instant::now,
    zone: () -> ZoneId = ZoneId::systemDefault,
    compute: CoroutineDispatcher = Dispatchers.Default,
    history: StateFlow<HistoryState> = MutableStateFlow(HistoryState()),
    recommendations: Flow<YouTubeRecommendations> = flowOf(YouTubeRecommendations()),
    hasPlaybackAccess: () -> Boolean = { true },
    watchNext: Flow<List<HistoryEntry>> = flowOf(emptyList()),
) : ViewModel() {
    private val section = MutableStateFlow(YouTubeSection.SUBSCRIPTIONS)
    private val filter = MutableStateFlow<VideoFilter?>(null)
    private var resumeCount = 0
    private val resumes = MutableStateFlow<Int?>(resumeCount)
    private val message = TransientMessage(viewModelScope)

    private val appShelves: Flow<YouTubeRecommendations?> = resumes.transformLatest { resumed ->
        emit(null)
        if (resumed != null) {
            recommendations.catch { error ->
                if (error is CancellationException || error !is Exception) throw error
                emit(YouTubeRecommendations(note = "Couldn't read YouTube recommendations on this TV."))
            }.collect { emit(it) }
        }
    }

    private val profileUploads = library.videos(profile).onStart { emit(null) }

    private val uploads = combine(profileUploads, appShelves, filter, library.status(profile)) { videos, shelves, selected, status ->
        val instant = now()
        val nowMs = instant.toEpochMilli()
        val zoneId = zone()
        val fromApp = shelves?.subscriptions.orEmpty().distinctBy { it.videoId }
        val current = when {
            fromApp.isEmpty() -> selected?.takeUnless { it == VideoFilter.APP } ?: VideoFilter.ALL
            status == YouTubeStatus.NotSetUp -> VideoFilter.APP
            else -> selected ?: VideoFilter.APP
        }
        val rows = filterVideos(videos.orEmpty(), current, nowMs, fromApp)
        val cards = when {
            current == VideoFilter.APP -> appCards(rows, videos)
            videos == null -> null
            else -> rows.map { VideoCardUi(it, formatStatDate(it.publishedAt, instant, zoneId)) }
        }
        Listing(
            section = YouTubeSection.SUBSCRIPTIONS,
            cards = cards,
            filter = current,
            counts = videoFilterCounts(videos.orEmpty(), nowMs, fromApp),
        )
    }

    private val recommendationsWithChannels = appShelves.combine(profileUploads) { shelves, videos ->
        val cards = shelves?.let { appCards(it.videos.distinctBy { video -> video.videoId }, videos) }
        val note = shelves?.note ?: "YouTube hasn't shared any videos with this TV.".takeIf { cards?.isEmpty() == true }
        Listing(YouTubeSection.RECOMMENDED, cards, note = note)
    }

    private fun appCards(rows: List<YouTubeVideo>, uploads: List<YouTubeVideo>?): List<VideoCardUi> {
        val byId = uploads.orEmpty().associateBy { it.videoId }
        return rows.map { VideoCardUi(it.withUploadChannel(byId), "") }
    }

    private val appProgress = combine(history, resumes) { saved, resumed ->
        resumed.takeIf { saved.enabled }
    }.distinctUntilChanged().flatMapLatest { active ->
        if (active == null) flowOf(emptyList()) else watchNext.onStart { emit(emptyList()) }
    }

    private val listing = section.flatMapLatest { selected ->
        when (selected) {
            YouTubeSection.SUBSCRIPTIONS -> uploads
            YouTubeSection.RECOMMENDED -> recommendationsWithChannels
            YouTubeSection.CONTINUE, YouTubeSection.HISTORY -> combine(history, appProgress) { saved, shared ->
                val cards = if (saved.enabled) {
                    historyCards(saved.entries, shared, selected == YouTubeSection.CONTINUE, now(), zone())
                } else emptyList()
                val note = when {
                    !saved.enabled -> "Turn on YouTube history for this profile to save progress on this TV."
                    !hasPlaybackAccess() -> "Allow notification access so Overwatch can track YouTube playback."
                    else -> null
                }
                Listing(selected, cards, note = note)
            }
        }
    }.flowOn(compute)

    private val channelCount: Flow<Int> = library.channels(profile).map { it.size }

    val state: StateFlow<YouTubeUiState> = combine(listing, library.status(profile), channelCount, message.text) { listing, status, channels, text ->
        YouTubeUiState(
            cards = listing.cards,
            filter = listing.filter,
            counts = listing.counts,
            status = status,
            channelCount = channels,
            section = listing.section,
            note = if (listing.section == YouTubeSection.SUBSCRIPTIONS && listing.filter != VideoFilter.APP) {
                youtubeNote(status, (listing.counts[VideoFilter.ALL] ?: 0) > 0)
            } else listing.note,
            message = text,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS, replayExpirationMillis = 0),
        YouTubeUiState(null, VideoFilter.ALL, emptyMap(), YouTubeStatus.Loading, 0, null, null),
    )

    fun setSection(section: YouTubeSection) {
        this.section.value = section
    }

    fun setFilter(filter: VideoFilter) {
        this.filter.value = filter
    }

    fun play(video: YouTubeVideo, positionMs: Long = 0L) {
        viewModelScope.launch {
            try {
                if (launcher.play(video, profile, positionMs) == VideoLaunch.NotInstalled) message.show(YOUTUBE_NOT_INSTALLED_MESSAGE)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not start a video: ${e.javaClass.simpleName}")
                message.show(YOUTUBE_OPEN_FAILED_MESSAGE)
            }
        }
    }

    fun onPause() {
        resumes.value = null
    }

    fun onResume() {
        resumes.value = ++resumeCount
        viewModelScope.launch {
            try {
                library.refresh(profile)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not refresh YouTube: ${e.javaClass.simpleName}")
            }
        }
    }

    class Factory(private val create: () -> YouTubeViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }
}

private fun historyCards(
    local: List<HistoryEntry>,
    shared: List<HistoryEntry>,
    resume: Boolean,
    now: Instant,
    zone: ZoneId,
): List<VideoCardUi> {
    val entries = local.map { it to false } + shared.map { it to true }
    // Pick the newest progress before filtering so an old resume point can't revive a finished video.
    return entries.sortedByDescending { it.first.watchedAt }
        .distinctBy { it.first.video.videoId }
        .mapNotNull { (entry, fromApp) ->
            val source = if (fromApp) "YouTube app · " else ""
            when {
                !resume -> VideoCardUi(entry.video, source + formatStatDate(entry.watchedAt, now, zone))
                !entry.canResume -> null
                else -> VideoCardUi(
                    entry.video,
                    source + resumeLabel(entry.positionMs),
                    entry.positionMs,
                    (entry.positionMs.toFloat() / entry.durationMs).coerceIn(0f, 1f),
                )
            }
        }
}

private fun resumeLabel(positionMs: Long): String {
    val seconds = positionMs / 1000
    val hours = seconds / 3600
    val minutes = seconds / 60 % 60
    val prefix = if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}" else minutes.toString()
    return "Resume at $prefix:${(seconds % 60).toString().padStart(2, '0')}"
}

fun youtubeNote(status: YouTubeStatus, hasCache: Boolean): String? = when {
    status == YouTubeStatus.Unreachable && hasCache -> "Couldn't reach YouTube. Showing what was saved."
    status is YouTubeStatus.Ready && status.failing == 1 -> "1 channel couldn't be updated."
    status is YouTubeStatus.Ready && status.failing > 1 -> "${status.failing} channels couldn't be updated."
    else -> null
}

fun youtubeEmptyText(state: YouTubeUiState): String? = when {
    state.needsSetup -> if (state.subscriptions) ADD_CHANNELS_COPY else state.note
    !state.cards.isNullOrEmpty() -> null
    state.section == YouTubeSection.CONTINUE -> "No unfinished videos. Overwatch saves your place in videos it can identify on this TV."
    state.section == YouTubeSection.HISTORY -> "Overwatch shows videos it can identify while you watch YouTube on this TV."
    state.section == YouTubeSection.RECOMMENDED -> "Getting recommendations..."
    state.cards == null -> if (state.status == YouTubeStatus.Loading) YOUTUBE_LOADING else YOUTUBE_UNREACHABLE
    else -> YOUTUBE_NO_UPLOADS.takeIf { (state.counts[VideoFilter.ALL] ?: 0) == 0 }
}
