package com.garulf.overwatch.cameras.ui

import com.garulf.overwatch.cameras.Clip

internal const val CAMERA_LIVE = "Live"
internal const val CAMERA_OFFLINE = "Offline"
internal const val CAMERA_OFF = "Camera is off"
internal const val CLIPS_LOADING = "Loading clips…"
internal const val CLIPS_NONE = "No clips in the last 24 hours."
internal const val CLIPS_FAILED = "Couldn't load clips."
internal const val CAMERAS_LOADING = "Loading cameras…"
internal const val CAMERAS_NONE = "Frigate shows no cameras to this account."

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS
private const val CLOCK_AFTER_HOURS = 12

internal fun clipAge(clip: Clip, nowMs: Long, clockTime: (Long) -> String): String {
    val startMs = (clip.start * 1000).toLong()
    val age = (nowMs - startMs).coerceAtLeast(0)
    return when {
        clip.end == null -> "Now"
        age < HOUR_MS -> "${(age / MINUTE_MS).coerceAtLeast(1)} min ago"
        age < CLOCK_AFTER_HOURS * HOUR_MS -> "${age / HOUR_MS}h ago"
        else -> clockTime(startMs)
    }
}

internal fun pictureAge(ageMs: Long): String = when {
    ageMs < MINUTE_MS -> "${(ageMs / 1000).coerceAtLeast(1)}s"
    else -> "${ageMs / MINUTE_MS} min"
}
