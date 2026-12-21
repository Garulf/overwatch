package com.garulf.overwatch.plex.play

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import java.util.Date
import kotlinx.coroutines.delay

internal fun finishAt(now: Long, duration: Long?, position: Long, speed: Float): Long? {
    if (duration == null || duration <= position || speed <= 0f) return null
    return now + ((duration - position) / speed.toDouble()).toLong()
}

@Composable
internal fun finishTime(duration: Long?, position: Long, speed: Float = 1f): String? {
    val context = LocalContext.current
    val clock by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(1000)
            value = System.currentTimeMillis()
        }
    }
    return finishAt(clock, duration, position, speed)?.let { DateFormat.getTimeFormat(context).format(Date(it)) }
}
