package com.garulf.overwatch.plex.live.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveHealthTest {
    private val health = LiveHealth()

    private fun after(ms: Long, waiting: Boolean = false, playing: Boolean = false, buffered: (Long) -> Long = { 0 }): List<LiveCondition> =
        (1..ms / 500).map { health.tick(waiting, playing, buffered(it), 500) }

    @Test
    fun aPictureThatFreezesIsNoticedOnceUntilItFreezesAgain() {
        health.ready()
        assertFalse(LiveCondition.STALLED in after(STALL_LIMIT_MS - 500, waiting = true))
        assertEquals(listOf(LiveCondition.STALLED), after(500, waiting = true))
        assertFalse(LiveCondition.STALLED in after(STALL_LIMIT_MS - 500, waiting = true))
    }

    @Test
    fun aStreamThatNeverPlayedGetsMoreTime() {
        assertFalse(LiveCondition.STALLED in after(START_LIMIT_MS - 500, waiting = true))
        assertEquals(listOf(LiveCondition.STALLED), after(500, waiting = true))
    }

    @Test
    fun aSlowStreamThatStillLoadsIsLeftAlone() {
        health.ready()
        assertTrue(after(120_000, waiting = true, buffered = { it }).all { it == LiveCondition.FINE })
    }

    @Test
    fun aPausedChannelIsNotStuck() {
        health.ready()
        assertTrue(after(120_000).all { it == LiveCondition.FINE })
    }

    @Test
    fun onlyPlayingWithoutABreakIsSteady() {
        assertFalse(LiveCondition.STEADY in after(STEADY_MS - 500, playing = true))
        after(500, waiting = true)
        assertFalse(LiveCondition.STEADY in after(STEADY_MS - 500, playing = true))
        assertEquals(listOf(LiveCondition.STEADY), after(500, playing = true))
    }

    @Test
    fun anotherStreamStartsOver() {
        health.ready()
        after(STALL_LIMIT_MS - 500, waiting = true)
        health.begin()
        assertFalse(health.played)
        assertFalse(LiveCondition.STALLED in after(STALL_LIMIT_MS, waiting = true))
    }
}
