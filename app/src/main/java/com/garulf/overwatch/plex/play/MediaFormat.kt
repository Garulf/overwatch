package com.garulf.overwatch.plex.play

import com.garulf.overwatch.plex.PlexItem

private const val MINUTE_MS = 60_000L

fun formatTimeLeft(item: PlexItem): String? =
    item.durationMs?.let { formatRuntime(it - item.viewOffsetMs) }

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

fun formatResolution(raw: String?): String? = when (val value = raw?.lowercase()) {
    null, "" -> null
    "4k" -> "4K"
    "1080", "720" -> "${value}p"
    else -> value.uppercase()
}
