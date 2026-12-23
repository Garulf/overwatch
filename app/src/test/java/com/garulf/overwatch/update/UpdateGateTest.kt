package com.garulf.overwatch.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateGateTest {
    private fun state(screenOn: Boolean, systemUser: Boolean, overwatchVisible: Boolean) =
        TvState(screenOn, systemUser, overwatchVisible)

    @Test
    fun screenOffInstalls() {
        assertEquals(GateDecision.INSTALL, decide(state(false, true, false)))
    }

    @Test
    fun screenOffInstallsEvenWithOverwatchVisible() {
        assertEquals(GateDecision.INSTALL, decide(state(false, true, true)))
    }

    @Test
    fun screenOffInstallsEvenForSecondaryUser() {
        assertEquals(GateDecision.INSTALL, decide(state(false, false, false)))
    }

    @Test
    fun systemUserWithOverwatchHiddenInstalls() {
        assertEquals(GateDecision.INSTALL, decide(state(true, true, false)))
    }

    @Test
    fun overwatchVisibleAsks() {
        assertEquals(GateDecision.ASK, decide(state(true, true, true)))
    }

    @Test
    fun secondaryUserWaitsForSleep() {
        assertEquals(GateDecision.WAIT_FOR_SLEEP, decide(state(true, false, false)))
    }

    @Test
    fun openPlayerWaitsEvenWithOverwatchVisible() {
        assertEquals(GateDecision.WAIT_FOR_PLAYER, decide(TvState(true, true, overwatchVisible = true, playerOpen = true)))
    }

    @Test
    fun openPlayerWaitsWithOverwatchHidden() {
        assertEquals(GateDecision.WAIT_FOR_PLAYER, decide(TvState(true, true, overwatchVisible = false, playerOpen = true)))
    }

    @Test
    fun screenOffInstallsEvenWithAPlayerOpen() {
        assertEquals(GateDecision.INSTALL, decide(TvState(false, true, overwatchVisible = false, playerOpen = true)))
    }

    @Test
    fun aStreamIsPossibleOnlyWhileTheScreenIsOn() {
        val player = TvState(screenOn = true, systemUserForeground = true, overwatchVisible = false, playerOpen = true)
        val otherUser = state(true, false, false)

        assertTrue(player.mayBeStreaming)
        assertTrue(otherUser.mayBeStreaming)
        assertFalse(player.copy(screenOn = false).mayBeStreaming)
        assertFalse(otherUser.copy(screenOn = false).mayBeStreaming)
        assertFalse(state(true, true, true).mayBeStreaming)
    }
}
