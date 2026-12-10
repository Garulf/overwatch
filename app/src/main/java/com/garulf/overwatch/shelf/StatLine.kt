package com.garulf.overwatch.shelf

import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.ui.NOT_PLAYED_YET
import com.garulf.overwatch.games.ui.formatTwoWeeks
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.play.episodeNumbers
import com.garulf.overwatch.plex.play.formatRemaining
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val monthDay = DateTimeFormatter.ofPattern("MMM d", Locale.US)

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

private fun relativeTime(lastLaunchedAt: Instant, now: Instant, zone: ZoneId): String {
    val elapsed = Duration.between(lastLaunchedAt, now)
    val launchedDate = lastLaunchedAt.atZone(zone).toLocalDate()
    return when {
        elapsed.toMinutes() < 1 -> "JUST NOW"
        elapsed.toMinutes() < 60 -> "${elapsed.toMinutes()} MIN AGO"
        launchedDate == now.atZone(zone).toLocalDate().minusDays(1) -> "YESTERDAY"
        elapsed.toHours() < 24 -> elapsed.toHours().let { "$it ${if (it == 1L) "HR" else "HRS"} AGO" }
        elapsed.toDays() < 7 -> "${elapsed.toDays()} DAYS AGO"
        else -> launchedDate.format(monthDay).uppercase(Locale.US)
    }
}

fun formatMediaStat(item: PlexItem, tag: String? = null): String {
    return (episodeNumbers(item) + listOfNotNull(tag?.let { "NEW" }, formatRemaining(item))).joinToString(" · ")
}
