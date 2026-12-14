package com.garulf.overwatch.update

import org.junit.Assert.assertEquals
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
}
