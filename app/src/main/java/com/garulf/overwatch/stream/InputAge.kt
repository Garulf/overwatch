package com.garulf.overwatch.stream

import com.limelight.binding.video.LatencyHistogram

private const val NANOS_PER_MS = 1_000_000L
private const val NANOS_PER_TENTH = NANOS_PER_MS / 10

/** How old key presses and stick movements are when Android hands them over. */
internal class InputAge {
    private val tenthsOfMs = LatencyHistogram()

    /** Takes the event's time on the clock of [android.os.SystemClock.uptimeMillis], which [System.nanoTime] shares. */
    fun record(eventTimeMs: Long, nowNanos: Long = System.nanoTime()) =
        tenthsOfMs.record((nowNanos - eventTimeMs * NANOS_PER_MS) / NANOS_PER_TENTH)

    fun text(): String? {
        if (tenthsOfMs.isEmpty) return null
        return "Input reaches Overwatch after p50/p95: ${shown(50)} / ${shown(95)} ms"
    }

    private fun shown(percent: Int): String {
        val tenths = tenthsOfMs.percentile(percent)
        return if (tenths == LatencyHistogram.LONGEST_MS) "${tenths / 10}+" else "${tenths / 10}.${tenths % 10}"
    }
}
