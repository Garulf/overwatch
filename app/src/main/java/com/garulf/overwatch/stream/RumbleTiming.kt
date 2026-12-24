package com.garulf.overwatch.stream

private const val FRESH_MS = 3L
private const val QUIET_MS = 25L
private const val MAX_WAIT_MS = 100L

/**
 * Picks the moment for each vibrator change. Android 14 and older restart the whole TV when a change lands while
 * the system's input thread hands over a controller report. That thread sleeps between reports, so a change goes out
 * right after one arrives, or once the controllers have been quiet for a while.
 */
class RumbleTiming(
    private val vibrate: (slot: Int, level: RumbleLevel) -> Unit,
    private val after: (delayMs: Long, block: () -> Unit) -> Unit,
    private val now: () -> Long,
) {
    private class Change(var level: RumbleLevel, val since: Long)

    private val waiting = LinkedHashMap<Int, Change>()
    private var lastInputAt: Long? = null
    private var checking = false

    fun submit(slot: Int, level: RumbleLevel) {
        val held = waiting[slot]
        if (held != null) held.level = level else waiting[slot] = Change(level, now())
        if (quiet()) sendNext()
        checkLater()
    }

    /** Call for every input event, with the time Android stamped on it. */
    fun inputArrived(eventTimeMs: Long) {
        lastInputAt = now()
        if (now() - eventTimeMs <= FRESH_MS) sendNext()
    }

    /** Drops what was waiting. Returns the slots whose vibrator never heard about its last change. */
    fun clear(): Set<Int> = waiting.keys.toSet().also { waiting.clear() }

    private fun quiet() = lastInputAt.let { it == null || now() - it >= QUIET_MS }

    private fun sendNext() {
        val (slot, change) = waiting.entries.firstOrNull() ?: return
        waiting.remove(slot)
        vibrate(slot, change.level)
    }

    private fun checkLater() {
        if (checking || waiting.isEmpty()) return
        checking = true
        after(QUIET_MS) {
            checking = false
            val oldest = waiting.values.firstOrNull()
            if (oldest != null && (quiet() || now() - oldest.since >= MAX_WAIT_MS)) sendNext()
            checkLater()
        }
    }
}
