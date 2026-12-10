package com.garulf.overwatch.plex.play

import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val MINUTE_MS = 60_000L

fun formatTimeLeft(item: PlexItem): String? =
    item.durationMs?.let { formatRuntime(it - item.viewOffsetMs) }

fun formatRemaining(item: PlexItem): String? =
    if (item.viewOffsetMs > 0) formatTimeLeft(item)?.let { "$it LEFT" } else formatRuntime(item.durationMs)

fun episodeNumbers(item: PlexItem): List<String> =
    if (item.kind == PlexKind.EPISODE) {
        listOfNotNull(item.parentIndex?.let { "S$it" }, item.index?.let { "E$it" })
    } else {
        emptyList()
    }

fun formatRuntime(durationMs: Long?): String? {
    if (durationMs == null || durationMs <= 0) return null
    val totalMinutes = (durationMs + MINUTE_MS - 1) / MINUTE_MS
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    val hoursText = if (hours == 1L) "1 HR" else "$hours HRS"
    return when {
        hours == 0L -> "$minutes MIN"
        minutes == 0L -> hoursText
        else -> "$hoursText $minutes MIN"
    }
}

/** Stat-column length such as "2 h 4 min". */
fun formatStatDuration(durationMs: Long?): String? {
    if (durationMs == null || durationMs <= 0) return null
    val totalMinutes = (durationMs + MINUTE_MS - 1) / MINUTE_MS
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours == 0L -> "$minutes min"
        minutes == 0L -> "$hours h"
        else -> "$hours h $minutes min"
    }
}

fun formatStatTimeLeft(item: PlexItem): String? = item.durationMs?.let { formatStatDuration(it - item.viewOffsetMs) }

private val monthDay = DateTimeFormatter.ofPattern("MMM d", Locale.US)
private val monthDayYear = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

/** Stat-column date: "Today", "Yesterday", "Dec 7", "Dec 7, 2025" or "Never". */
fun formatLastWatched(lastViewedAtMs: Long?, now: Instant, zone: ZoneId): String {
    if (lastViewedAtMs == null) return "Never"
    val date = Instant.ofEpochMilli(lastViewedAtMs).atZone(zone).toLocalDate()
    val today = now.atZone(zone).toLocalDate()
    return when {
        date == today -> "Today"
        date == today.minusDays(1) -> "Yesterday"
        date.year == today.year -> date.format(monthDay)
        else -> date.format(monthDayYear)
    }
}
