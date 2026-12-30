package com.garulf.overwatch.youtube.play

import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shelf.LaunchRecorder
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.itemKey
import com.garulf.overwatch.youtube.watchUrl
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException

const val YOUTUBE_TV_PACKAGE = "com.google.android.youtube.tv"
const val YOUTUBE_NOT_INSTALLED_MESSAGE = "YouTube isn't installed on this TV."

enum class VideoStart { APP, OTHER_HANDLER, NONE }

fun interface VideoStarter {
    fun start(url: String): VideoStart
}

sealed interface VideoLaunch {
    data object Started : VideoLaunch
    data object NotInstalled : VideoLaunch
}

class VideoLauncher(
    private val starter: VideoStarter,
    private val recorder: LaunchRecorder,
    private val clock: () -> Instant,
    private val elapsed: () -> Long = { 0L },
    private val onYouTubeStart: (YouTubeVideo, ProfileId, Long) -> Unit = { _, _, _ -> },
    private val stopTracking: () -> Unit = {},
    private val recordRecent: suspend (ProfileId, YouTubeVideo, Long) -> Unit = { _, _, _ -> },
) {
    suspend fun play(video: YouTubeVideo, profile: ProfileId, positionMs: Long = 0L): VideoLaunch {
        val startedAt = elapsed()
        val start = starter.start(watchUrl(video.videoId, positionMs))
        if (start == VideoStart.NONE) return VideoLaunch.NotInstalled
        if (start == VideoStart.APP) onYouTubeStart(video, profile, startedAt) else stopTracking()
        try {
            val at = clock().toEpochMilli()
            recorder.record(profile.value, video.itemKey, at)
            if (positionMs == 0L) recordRecent(profile, video, at)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        return VideoLaunch.Started
    }
}
