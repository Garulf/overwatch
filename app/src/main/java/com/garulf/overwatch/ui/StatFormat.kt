package com.garulf.overwatch.ui

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val monthDay = DateTimeFormatter.ofPattern("MMM d", Locale.US)
private val monthDayYear = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

/** Stat-column date: "Today", "Yesterday", "Dec 7", "Dec 7, 2025" or "Never". */
fun formatStatDate(epochMs: Long?, now: Instant, zone: ZoneId): String {
    if (epochMs == null) return "Never"
    val date = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
    val today = now.atZone(zone).toLocalDate()
    return when {
        date == today -> "Today"
        date == today.minusDays(1) -> "Yesterday"
        date.year == today.year -> date.format(monthDay)
        else -> date.format(monthDayYear)
    }
}
