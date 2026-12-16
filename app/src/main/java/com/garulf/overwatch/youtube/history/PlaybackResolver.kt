package com.garulf.overwatch.youtube.history

import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo

private val validId = Regex("[A-Za-z0-9_-]{11}")

internal fun resolvePlayback(sample: PlaybackSample, candidates: List<YouTubeVideo>): YouTubeVideo? {
    if (sample.ad || sample.durationMs !in 1..MAX_PLAYBACK_MS || sample.positionMs !in 0..sample.durationMs) return null
    val title = sample.title.playbackLabel()
    val artist = sample.artist.playbackLabel().ifEmpty { null }
    if (title.isEmpty() || title.length > 1_024 || artist.orEmpty().length > 512) return null
    sample.videoId?.let { id ->
        if (!validId.matches(id)) return null
        return YouTubeVideo(id, ChannelId(""), artist, title, 0L, sample.durationMs)
    }

    return candidates.asSequence()
        .filter { it.title.playbackLabel() == title && validId.matches(it.videoId) }
        .groupBy { it.videoId }
        .values.asSequence()
        .mapNotNull { rows -> sample.resolveCandidate(rows, title, artist) }
        .singleOrNull()
}

private fun PlaybackSample.resolveCandidate(rows: List<YouTubeVideo>, title: String, artist: String?): YouTubeVideo? {
    if (rows.none { matches(it) }) return null
    var channel = ChannelId("")
    for (row in rows) {
        val author = row.channelTitle.playbackLabel()
        if (author.isNotEmpty() && !author.equals(artist, ignoreCase = true)) return null
        if (row.durationMs != null && !agreesWithDuration(row.durationMs)) return null
        if (row.channelId.value.isNotBlank()) {
            if (row.channelId.value.length > 128 || channel.value.isNotEmpty() && row.channelId != channel) return null
            channel = row.channelId
        }
    }
    return YouTubeVideo(rows.first().videoId, channel, artist, title, rows.maxOf { it.publishedAt }, durationMs)
}
