package com.garulf.overwatch.plex.ui

import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.play.formatRuntime
import com.garulf.overwatch.plex.play.formatTimeLeft

private const val NEW_EPISODE_WINDOW_MS = 7 * 24 * 60 * 60 * 1000L

fun nextUp(
    showKey: String,
    onDeck: PlexItem?,
    continueItems: List<PlexItem>,
    fallbackEpisodes: List<PlexItem>,
): PlexItem? =
    onDeck
        ?: continueItems.firstOrNull { it.grandparentRatingKey == showKey }
        ?: fallbackEpisodes.asSequence()
            .filter { it.viewOffsetMs > 0 && it.viewOffsetMs < (it.durationMs ?: Long.MAX_VALUE) }
            .maxByOrNull { it.lastViewedAt ?: 0L }
        ?: fallbackEpisodes.firstOrNull { it.viewCount == 0 }
        ?: fallbackEpisodes.firstOrNull()

fun episodeSuffix(episode: PlexItem): String =
    listOfNotNull(episode.parentIndex?.let { "S$it" }, episode.index?.let { "E$it" })
        .joinToString(" ")
        .let { if (it.isEmpty()) "" else " $it" }

private fun isRegular(season: PlexItem) = (season.index ?: 0) >= 1

fun firstRegularSeason(seasons: List<PlexItem>): PlexItem? =
    seasons.filter(::isRegular).minByOrNull { it.index ?: 0 } ?: seasons.firstOrNull()

internal fun fallbackSeason(seasons: List<PlexItem>): PlexItem? {
    val playable = seasons.filter { it.leafCount != 0 }
    val unfinished = playable.filter {
        isRegular(it) && (it.leafCount == null || (it.viewedLeafCount ?: 0) < it.leafCount)
    }
    return firstRegularSeason(unfinished.ifEmpty { playable })
}

fun countedSeasons(seasons: List<PlexItem>): Int = seasons.count(::isRegular)

/** The seasons a show shuffle draws from: the regular ones, or the specials when a show has nothing else. */
fun shuffleSeasons(seasons: List<PlexItem>): List<PlexItem> = seasons.filter(::isRegular).ifEmpty { seasons }

fun isNewEpisode(episode: PlexItem, now: Long): Boolean {
    val addedAt = episode.addedAt ?: return false
    return episode.viewOffsetMs == 0L && episode.viewCount == 0 && now - addedAt in 0..NEW_EPISODE_WINDOW_MS
}

fun episodeNumber(episode: PlexItem): String = episode.index?.let { "E$it" }.orEmpty()

fun episodeLength(episode: PlexItem): String {
    val length = formatRuntime(episode.durationMs) ?: return ""
    val left = formatTimeLeft(episode)?.takeIf { episode.viewOffsetMs > 0 }
    return if (left == null) length else "$length · $left LEFT"
}
