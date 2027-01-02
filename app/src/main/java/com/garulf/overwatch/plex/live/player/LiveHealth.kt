package com.garulf.overwatch.plex.live.player

internal const val STALL_LIMIT_MS = 15_000L
internal const val START_LIMIT_MS = 30_000L
internal const val STEADY_MS = 30_000L

internal enum class LiveCondition { FINE, STEADY, STALLED }

/** Notices when a stream stops sending video without an error, and when it has played long enough to be trusted again. */
internal class LiveHealth {
    var played = false
        private set
    private var stillMs = 0L
    private var steadyMs = 0L
    private var lastBufferedMs = 0L

    fun begin() {
        played = false
        stillMs = 0
        steadyMs = 0
        lastBufferedMs = 0
    }

    fun ready() {
        played = true
    }

    /** [waiting] is true while the person wants to watch and there is nothing to show. */
    fun tick(waiting: Boolean, playing: Boolean, bufferedMs: Long, ms: Long): LiveCondition {
        stillMs = if (waiting && bufferedMs == lastBufferedMs) stillMs + ms else 0
        steadyMs = if (playing) steadyMs + ms else 0
        lastBufferedMs = bufferedMs
        return when {
            stillMs >= (if (played) STALL_LIMIT_MS else START_LIMIT_MS) -> LiveCondition.STALLED.also { stillMs = 0 }
            steadyMs >= STEADY_MS -> LiveCondition.STEADY
            else -> LiveCondition.FINE
        }
    }
}
