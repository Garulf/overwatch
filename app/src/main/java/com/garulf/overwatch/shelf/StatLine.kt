package com.garulf.overwatch.shelf

import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.formatRuntime
import com.garulf.overwatch.plex.play.formatTimeLeft
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val monthDay = DateTimeFormatter.ofPattern("MMM d", Locale.US)

fun formatLastOpened(lastLaunchedAt: Instant?, now: Instant, zone: ZoneId): String {
    if (lastLaunchedAt == null) return "NOT OPENED YET"
    val elapsed = Duration.between(lastLaunchedAt, now)
    val launchedDate = lastLaunchedAt.atZone(zone).toLocalDate()
    val text = when {
        elapsed.toMinutes() < 1 -> "JUST NOW"
        elapsed.toMinutes() < 60 -> "${elapsed.toMinutes()} MIN AGO"
        launchedDate == now.atZone(zone).toLocalDate().minusDays(1) -> "YESTERDAY"
        elapsed.toHours() < 24 -> elapsed.toHours().let { "$it ${if (it == 1L) "HR" else "HRS"} AGO" }
        elapsed.toDays() < 7 -> "${elapsed.toDays()} DAYS AGO"
        else -> launchedDate.format(monthDay).uppercase(Locale.US)
    }
    return "LAST OPENED $text"
}

fun formatMediaStat(item: PlexItem, tag: String? = null): String {
    val started = item.viewOffsetMs > 0
    val length = if (started) formatTimeLeft(item)?.let { "$it LEFT" } else formatRuntime(item.durationMs)
    val numbers = if (item.kind == PlexKind.EPISODE) {
        listOfNotNull(item.parentIndex?.let { "S$it" }, item.index?.let { "E$it" })
    } else {
        emptyList()
    }
    return (numbers + listOfNotNull(tag?.let { "NEW" }, length)).joinToString(" · ")
}
