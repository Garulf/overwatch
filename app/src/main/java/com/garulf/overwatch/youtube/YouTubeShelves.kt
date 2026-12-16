package com.garulf.overwatch.youtube

import android.database.Cursor
import com.garulf.overwatch.youtube.play.YOUTUBE_TV_PACKAGE

private const val MAX_PREVIEWS = 100

internal enum class YouTubeShelf { RECOMMENDED, SUBSCRIPTIONS, OTHER }

internal fun Cursor.readYouTubeChannels(): Map<Long, YouTubeShelf> {
    val id = getColumnIndexOrThrow("_id")
    val owner = getColumnIndexOrThrow("package_name")
    val key = getColumnIndex("system_channel_key")
    val name = getColumnIndex("display_name")
    val channels = mutableMapOf<Long, YouTubeShelf>()
    while (moveToNext()) {
        if (getString(owner) != YOUTUBE_TV_PACKAGE) continue
        val channel = longOrNull(id) ?: continue
        channels[channel] = when (textOrNull(key)) {
            "yt_158" -> YouTubeShelf.RECOMMENDED
            "yt_457" -> YouTubeShelf.SUBSCRIPTIONS
            "yt_249" -> YouTubeShelf.OTHER
            else -> when (textOrNull(name)) {
                "Recommended for you" -> YouTubeShelf.RECOMMENDED
                "Subscriptions" -> YouTubeShelf.SUBSCRIPTIONS
                else -> YouTubeShelf.OTHER
            }
        }
    }
    return channels
}

internal fun Cursor.readYouTubePreviews(channels: Map<Long, YouTubeShelf>): YouTubeRecommendations {
    val owner = getColumnIndexOrThrow("package_name")
    val link = getColumnIndexOrThrow("intent_uri")
    val name = getColumnIndexOrThrow("title")
    val author = getColumnIndex("author")
    val duration = getColumnIndex("duration_millis")
    val channel = getColumnIndex("channel_id")
    val weight = getColumnIndex("weight")
    val separateShelves = channel >= 0 && channels.values.any { it != YouTubeShelf.OTHER }
    val videos = linkedMapOf<String, YouTubeVideo>()
    val recommended = linkedMapOf<String, Long?>()
    val subscriptions = linkedMapOf<String, Long?>()
    var hasListings = false
    while (moveToNext()) {
        if (getString(owner) != YOUTUBE_TV_PACKAGE) continue
        hasListings = true
        val title = textOrNull(name) ?: continue
        val id = listingVideoId(getString(link)) ?: continue
        val prior = videos[id]
        if (prior == null && videos.size >= MAX_PREVIEWS) continue
        val length = longOrNull(duration)?.takeIf { it > 0L }
        if (prior == null || prior.durationMs == null && length != null) {
            videos[id] = YouTubeVideo(id, ChannelId(""), textOrNull(author), title, 0L, length)
        }
        val channelId = longOrNull(channel) ?: continue
        val shelf = when (channels[channelId]) {
            YouTubeShelf.RECOMMENDED -> recommended
            YouTubeShelf.SUBSCRIPTIONS -> subscriptions
            else -> continue
        }
        val rank = longOrNull(weight)
        val previous = shelf[id]
        if (previous == null || rank != null && rank > previous) shelf[id] = rank
    }

    fun ranked(shelf: Map<String, Long?>) = shelf.entries.sortedByDescending { it.value }.map { videos.getValue(it.key) }

    val all = videos.values.toList()
    val home = if (separateShelves) ranked(recommended) else all
    val note = when {
        !hasListings -> "YouTube hasn't shared any videos with this TV."
        all.isEmpty() -> "Overwatch couldn't open any of the videos YouTube shared with this TV."
        home.isEmpty() -> "YouTube shared other videos, but no recommendations for you."
        else -> null
    }
    return YouTubeRecommendations(videos = home, note = note, subscriptions = ranked(subscriptions), allVideos = all)
}

private fun Cursor.textOrNull(column: Int): String? =
    if (column < 0) null else getString(column)?.trim()?.takeIf { it.isNotEmpty() }

private fun Cursor.longOrNull(column: Int): Long? = textOrNull(column)?.toLongOrNull()
