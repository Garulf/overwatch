package com.garulf.overwatch.plex.player

internal data class SeekPreview(val origin: Long, val steps: Int = 0) {
    fun step(forward: Boolean) = copy(steps = steps + if (forward) 1 else -1)

    fun target(duration: Long): Long {
        val seconds = when (val count = kotlin.math.abs(steps)) {
            0 -> 0L
            1 -> 10L
            2 -> 30L
            else -> 120L * (count - 2)
        }
        val delta = if (steps < 0) -seconds else seconds
        return (origin + delta * 1000).coerceIn(0L, duration.takeIf { it > 0 } ?: Long.MAX_VALUE)
    }
}
