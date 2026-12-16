package com.garulf.overwatch.youtube.history

import com.garulf.overwatch.youtube.YouTubeVideo
import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

internal fun ObservedSession.sameItem(other: ObservedSession): Boolean =
    token == other.token && sample.videoId == other.sample.videoId && sample.title == other.sample.title &&
        sample.artist == other.sample.artist && sample.durationMs == other.sample.durationMs && sample.ad == other.sample.ad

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
    val candidates = try {
        local()
    } catch (_: IOException) {
        emptyList()
    }
    resolvePlayback(sample, candidates)?.let { return it }
    val channel = sample.artist.playbackLabel()
    if (!lookupEnabled || channel.isEmpty()) return null

    // Don't send a search for a static player, an ad or a video skipped during startup.
    delay(2_000)
    val next = current() ?: return null
    if (!first.sameItem(next) || !next.sample.playing || next.sample.positionMs <= sample.positionMs ||
        next.sample.positionMs > sample.durationMs
    ) return null
    val found = try {
        lookup(sample.title.playbackLabel(), channel)
    } catch (_: IOException) {
        return null
    }
    currentCoroutineContext().ensureActive()
    if (current()?.let(first::sameItem) != true) return null
    val verified = found.filter {
        it.channelTitle.playbackLabel().equals(channel, ignoreCase = true) &&
            it.durationMs?.let(sample::agreesWithDuration) == true
    }
    return resolvePlayback(sample, candidates + verified)?.takeIf { match ->
        verified.any { it.videoId == match.videoId }
    }
}
