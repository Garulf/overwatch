package com.garulf.overwatch.shelf

import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.play.episodeNumbers
import com.garulf.overwatch.plex.play.formatRemaining
import com.garulf.overwatch.ui.NOT_PLAYED_YET
import com.garulf.overwatch.ui.formatTwoWeeks
import com.garulf.overwatch.ui.relativeTime
import java.time.Instant
import java.time.ZoneId

fun formatLastOpened(lastLaunchedAt: Instant?, now: Instant, zone: ZoneId): String {
    if (lastLaunchedAt == null) return "NOT OPENED YET"
    return "LAST OPENED ${relativeTime(lastLaunchedAt, now, zone)}"
}

fun formatGameStat(entry: GameEntry, lastUsedAt: Long?, now: Instant, zone: ZoneId): String {
    val twoWeeks = entry.steam?.playtime2WeeksMin ?: 0
    return when {
        twoWeeks > 0 -> "LAST TWO WEEKS: ${formatTwoWeeks(twoWeeks)}"
        lastUsedAt != null -> "LAST PLAYED ${relativeTime(Instant.ofEpochMilli(lastUsedAt), now, zone)}"
        else -> NOT_PLAYED_YET
    }
}

fun formatMediaStat(item: PlexItem, tag: String? = null): String {
    return (episodeNumbers(item) + listOfNotNull(tag?.let { "NEW" }, formatRemaining(item))).joinToString(" · ")
}
