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
import com.garulf.overwatch.youtube.YouTubeStatus
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.filterVideos
import com.garulf.overwatch.youtube.play.VideoLaunch
import com.garulf.overwatch.youtube.play.VideoLauncher
import com.garulf.overwatch.youtube.play.YOUTUBE_NOT_INSTALLED_MESSAGE
import com.garulf.overwatch.youtube.videoFilterCounts
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "YouTubeViewModel"

const val YOUTUBE_EXPLAINER =
    "YouTube doesn't share recommendations or watch history with other apps, so this page shows new uploads from your channels."
const val YOUTUBE_LOADING = "Getting new uploads..."
const val YOUTUBE_UNREACHABLE = "Couldn't reach YouTube."
const val YOUTUBE_OPEN_FAILED_MESSAGE = "Couldn't open this video."
const val YOUTUBE_NO_UPLOADS = "No uploads from your channels yet."

data class VideoCardUi(val video: YouTubeVideo, val dateLabel: String)

data class YouTubeUiState(
    val cards: List<VideoCardUi>?,
    val filter: VideoFilter,
    val counts: Map<VideoFilter, Int>,
    val status: YouTubeStatus,
    val channelCount: Int,
    val note: String?,
    val message: String?,
)

private class Listing(
    val cards: List<VideoCardUi>?,
    val filter: VideoFilter,
    val counts: Map<VideoFilter, Int>,
    val hasCache: Boolean,
)

class YouTubeViewModel(
    private val profile: ProfileId,
    private val library: YouTubeLibrary,
    private val launcher: VideoLauncher,
    now: () -> Instant = Instant::now,
    zone: () -> ZoneId = ZoneId::systemDefault,
    compute: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val filter = MutableStateFlow(VideoFilter.ALL)
    private val resumes = MutableStateFlow(0)
    private val message = TransientMessage(viewModelScope)

    private val listing: Flow<Listing> = combine(library.videos(profile), filter, resumes) { videos, filter, _ ->
        val instant = now()
        val nowMs = instant.toEpochMilli()
        val zoneId = zone()
        Listing(
            cards = videos?.let { filterVideos(it, filter, nowMs).map { video -> VideoCardUi(video, formatStatDate(video.publishedAt, instant, zoneId)) } },
            filter = filter,
            counts = videos?.let { videoFilterCounts(it, nowMs) }.orEmpty(),
            hasCache = !videos.isNullOrEmpty(),
        )
    }.flowOn(compute)

    private val channelCount: Flow<Int> = library.channels(profile).map { it.size }

    val state: StateFlow<YouTubeUiState> = combine(listing, library.status(profile), channelCount, message.text) { listing, status, channels, text ->
        YouTubeUiState(
            cards = listing.cards,
            filter = listing.filter,
            counts = listing.counts,
            status = status,
            channelCount = channels,
            note = youtubeNote(status, listing.hasCache),
            message = text,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS),
        YouTubeUiState(null, VideoFilter.ALL, emptyMap(), YouTubeStatus.Loading, 0, null, null),
    )

    fun setFilter(filter: VideoFilter) {
        this.filter.value = filter
    }

    fun play(video: YouTubeVideo) {
        viewModelScope.launch {
            try {
                if (launcher.play(video, profile) == VideoLaunch.NotInstalled) message.show(YOUTUBE_NOT_INSTALLED_MESSAGE)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not start a video: ${e.javaClass.simpleName}")
                message.show(YOUTUBE_OPEN_FAILED_MESSAGE)
            }
        }
    }

    fun onResume() {
        resumes.value++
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

fun youtubeNote(status: YouTubeStatus, hasCache: Boolean): String? = when {
    status == YouTubeStatus.Unreachable && hasCache -> "Couldn't reach YouTube. Showing what was saved."
    status is YouTubeStatus.Ready && status.failing == 1 -> "1 channel couldn't be updated."
    status is YouTubeStatus.Ready && status.failing > 1 -> "${status.failing} channels couldn't be updated."
    else -> null
}

/** The body text of an empty page, chosen from the status as well as the list so loading never reads as failure. */
fun youtubeEmptyText(state: YouTubeUiState): String? = when {
    state.status == YouTubeStatus.NotSetUp -> null
    state.cards == null -> if (state.status == YouTubeStatus.Loading) YOUTUBE_LOADING else YOUTUBE_UNREACHABLE
    state.cards.isEmpty() -> YOUTUBE_NO_UPLOADS.takeIf { (state.counts[VideoFilter.ALL] ?: 0) == 0 }
    else -> null
}
