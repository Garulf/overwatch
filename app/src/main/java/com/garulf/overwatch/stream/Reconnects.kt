package com.garulf.overwatch.stream

private const val GIVE_UP_AFTER_MS = 45_000L
private const val RECENT_MS = 300_000L
private const val MAX_RECENT = 3

/**
 * Decides whether a lost stream is picked up again. Moonshine closes the game after a minute without a client, and the
 * TV takes about 10 seconds to notice a loss, so there is no point in trying for longer than [GIVE_UP_AFTER_MS].
 */
class Reconnects {
    private val losses = ArrayDeque<Long>()
    private var giveUpAtMs: Long? = null

    val active get() = giveUpAtMs != null

    /** Called when a stream, or an attempt to pick it up, has failed. Returns true to try again. */
    fun tryAgain(nowMs: Long): Boolean {
        giveUpAtMs?.let { return nowMs < it }
        losses.removeAll { nowMs - it >= RECENT_MS }
        if (losses.size >= MAX_RECENT) return false
        losses.addLast(nowMs)
        giveUpAtMs = nowMs + GIVE_UP_AFTER_MS
        return true
    }

    /** The stream is back, or the viewer has been told that it isn't coming back. */
    fun settled() {
        giveUpAtMs = null
    }
}
