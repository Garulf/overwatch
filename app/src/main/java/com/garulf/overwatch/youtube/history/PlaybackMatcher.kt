package com.garulf.overwatch.youtube.history

import com.garulf.overwatch.youtube.YouTubeVideo
import kotlin.math.abs

internal data class PlaybackSample(
    val title: String?,
    val artist: String?,
    val positionMs: Long,
    val durationMs: Long,
    val playing: Boolean,
    val videoId: String? = null,
    val ad: Boolean = false,
    val paused: Boolean = false,
    val lastUpdateElapsedMs: Long = 0L,
)

internal const val LAUNCH_WINDOW_MS = 90_000L
private const val MIN_OBSERVATION_MS = 1_000L
private const val DURATION_TOLERANCE_MS = 2_000L
private val spaces = Regex("\\s+")

internal fun String?.playbackLabel(): String = this?.trim()?.replace(spaces, " ").orEmpty()

internal fun PlaybackSample.agreesWithDuration(duration: Long): Boolean =
    duration in 1..MAX_PLAYBACK_MS && abs(duration - durationMs) <= 1_000

internal fun PlaybackSample.matches(video: YouTubeVideo): Boolean {
    if (videoId != null) return videoId == video.videoId
    if (video.title.isBlank() || video.title.playbackLabel() != title.playbackLabel()) return false
    val channel = video.channelTitle.playbackLabel()
    if (channel.isNotBlank()) return channel.equals(artist.playbackLabel(), ignoreCase = true)
    val duration = video.durationMs ?: return false
    return duration >= 30_000 && durationMs >= 30_000 && agreesWithDuration(duration)
}

internal class PlaybackMatcher(
    private val video: YouTubeVideo,
    private val launchedAtElapsedMs: Long,
) {
    var confirmed = false
        private set
    var finished = false
        private set

    private var first: PlaybackSample? = null
    private var firstAt = 0L
    private var savedPosition = -1L

    fun sample(sample: PlaybackSample, nowElapsedMs: Long, watchedAt: Long): HistoryEntry? {
        if (finished) return null
        if (!confirmed && nowElapsedMs - launchedAtElapsedMs >= LAUNCH_WINDOW_MS) {
            finished = true
            return null
        }
        if (sample.ad || nowElapsedMs < launchedAtElapsedMs ||
            sample.lastUpdateElapsedMs > 0 && sample.lastUpdateElapsedMs < launchedAtElapsedMs
        ) {
            if (!confirmed) first = null
            return null
        }
        val initial = first
        if (!sample.matches(video) || sample.durationMs !in 1..MAX_PLAYBACK_MS ||
            initial != null && abs(sample.durationMs - initial.durationMs) > DURATION_TOLERANCE_MS
        ) {
            if (confirmed) finished = true
            first = null
            return null
        }
        if (sample.positionMs !in 0..sample.durationMs || !sample.playing && !(confirmed && sample.paused)) {
            if (!confirmed) first = null
            return null
        }

        if (!confirmed) {
            val elapsed = nowElapsedMs - firstAt
            if (initial == null || sample.positionMs < initial.positionMs ||
                sample.positionMs - initial.positionMs > elapsed * 4 + 2_000L
            ) {
                first = sample
                firstAt = nowElapsedMs
                return null
            }
            if (elapsed < MIN_OBSERVATION_MS || sample.positionMs == initial.positionMs) return null
            confirmed = true
        }

        if (sample.positionMs == savedPosition) return null
        savedPosition = sample.positionMs
        if (sample.durationMs - savedPosition <= 1_000L) finished = true
        return HistoryEntry(video, savedPosition, sample.durationMs, watchedAt)
    }
}
