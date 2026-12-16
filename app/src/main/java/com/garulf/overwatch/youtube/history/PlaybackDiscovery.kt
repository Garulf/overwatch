package com.garulf.overwatch.youtube.history

import com.garulf.overwatch.youtube.YouTubeVideo
import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

private const val SAMPLE_INTERVAL_MS = 2_000L
private const val MAX_STARTUP_SAMPLES = 5

internal fun ObservedSession.sameItem(other: ObservedSession): Boolean =
    token == other.token && sample.videoId == other.sample.videoId && sample.title == other.sample.title &&
        sample.artist == other.sample.artist && sample.durationMs == other.sample.durationMs && sample.ad == other.sample.ad

private fun ObservedSession.playingPosition(current: () -> ObservedSession?): Long? {
    val next = current() ?: return null
    if (!sameItem(next) || !next.sample.playing) return null
    return next.sample.positionMs.takeIf { it in 0..sample.durationMs }
}

private suspend fun ObservedSession.awaitProgress(current: () -> ObservedSession?): Long? {
    var previous = sample.positionMs
    repeat(MAX_STARTUP_SAMPLES) {
        delay(SAMPLE_INTERVAL_MS)
        val position = playingPosition(current) ?: return null
        if (position - previous in 1..(SAMPLE_INTERVAL_MS * 4 + 2_000L)) return position
        previous = position
    }
    return null
}

internal suspend fun discoverVideo(
    first: ObservedSession,
    lookupEnabled: Boolean,
    current: () -> ObservedSession?,
    local: suspend () -> List<YouTubeVideo>,
    lookup: suspend (String, String) -> List<YouTubeVideo>,
): YouTubeVideo? {
    val sample = first.sample
    if (!sample.playing || sample.ad || sample.durationMs !in 1..MAX_PLAYBACK_MS ||
        sample.positionMs !in 0..sample.durationMs || sample.title.isNullOrBlank() ||
        sample.title.length > 1_024 || sample.artist.orEmpty().length > 512
    ) return null
    if (sample.videoId != null) return resolvePlayback(sample, emptyList())
    suspend fun readCandidates() = try {
        local()
    } catch (_: IOException) {
        emptyList<YouTubeVideo>()
    }

    val initial = readCandidates()
    currentCoroutineContext().ensureActive()
    resolvePlayback(sample, initial)?.let { return it }

    // The player may still be starting while YouTube publishes its listings.
    val advanced = first.awaitProgress(current) ?: return null
    val candidates = initial + readCandidates()
    currentCoroutineContext().ensureActive()
    if ((first.playingPosition(current) ?: return null) < advanced) return null
    resolvePlayback(sample, candidates)?.let { return it }
    val channel = sample.artist.playbackLabel()
    if (!lookupEnabled || channel.isEmpty()) return null

    val found = try {
        lookup(sample.title.playbackLabel(), channel)
    } catch (_: IOException) {
        return null
    }
    currentCoroutineContext().ensureActive()
    if ((first.playingPosition(current) ?: return null) < advanced) return null
    val verified = found.filter {
        it.channelTitle.playbackLabel().equals(channel, ignoreCase = true) &&
            it.durationMs?.let(sample::agreesWithDuration) == true
    }
    return resolvePlayback(sample, candidates + verified)?.takeIf { match ->
        verified.any { it.videoId == match.videoId }
    }
}
