package com.garulf.overwatch.quick

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeHoldTest {
    private val hold = HomeHold()

    @Test
    fun shortPressGoesHome() {
        hold.press()
        assertTrue(hold.release())
    }

    @Test
    fun holdOpensQuickSettingsOnceAndDoesNotGoHome() {
        hold.press()
        assertTrue(hold.timerFired())
        assertFalse(hold.timerFired())
        assertFalse(hold.release())
    }

    @Test
    fun timerAfterReleaseDoesNothing() {
        hold.press()
        hold.release()
        assertFalse(hold.timerFired())
    }

    @Test
    fun canceledPressDoesNothing() {
        hold.press()
        hold.cancel()
        assertFalse(hold.timerFired())
        assertFalse(hold.release())
    }

    @Test
    fun nextPressStartsFresh() {
        hold.press()
        hold.timerFired()
        hold.release()
        hold.press()
        assertTrue(hold.release())
    }
}
