package com.garulf.overwatch.plex.ui

import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.play.formatRuntime
import com.garulf.overwatch.plex.play.formatTimeLeft

private const val NEW_EPISODE_WINDOW_MS = 7 * 24 * 60 * 60 * 1000L

fun nextUp(
    showKey: String,
    onDeck: PlexItem?,
    continueItems: List<PlexItem>,
    firstSeasonEpisodes: List<PlexItem>,
): PlexItem? =
    onDeck
        ?: continueItems.firstOrNull { it.grandparentRatingKey == showKey }
        ?: firstSeasonEpisodes.firstOrNull { it.viewCount == 0 }
        ?: firstSeasonEpisodes.firstOrNull()

fun episodeSuffix(episode: PlexItem): String = " S${episode.parentIndex ?: 0} E${episode.index ?: 0}"

fun isNewEpisode(episode: PlexItem, now: Long): Boolean {
    val addedAt = episode.addedAt ?: return false
    return episode.viewOffsetMs == 0L && now - addedAt in 0..NEW_EPISODE_WINDOW_MS
}

fun episodeNumber(episode: PlexItem): String = "E${episode.index ?: 0}"

fun episodeLength(episode: PlexItem): String {
    val length = formatRuntime(episode.durationMs)?.lowercase() ?: return ""
    val left = formatTimeLeft(episode)?.lowercase()?.takeIf { episode.viewOffsetMs > 0 }
    return if (left == null) length else "$length · $left left"
}
