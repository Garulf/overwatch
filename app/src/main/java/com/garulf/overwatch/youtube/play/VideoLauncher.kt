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
) {
    suspend fun play(video: YouTubeVideo, profile: ProfileId): VideoLaunch {
        if (starter.start(watchUrl(video.videoId)) == VideoStart.NONE) return VideoLaunch.NotInstalled
        try {
            recorder.record(profile.value, video.itemKey, clock().toEpochMilli())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        return VideoLaunch.Started
    }
}
