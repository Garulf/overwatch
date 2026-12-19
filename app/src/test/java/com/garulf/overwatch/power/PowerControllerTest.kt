package com.garulf.overwatch.power

import org.junit.Assert.assertEquals
import org.junit.Test

class PowerControllerTest {
    private var locks = 0

    @Test
    fun inactiveAdminNeedsSetup() {
        val controller = PowerController(isAdminActive = { false }, lockNow = { locks++ })
        assertEquals(SleepResult.NeedsSetup, controller.sleep())
        assertEquals(0, locks)
    }

    @Test
    fun deniedAdminCheckNeedsSetup() {
        val controller = PowerController(isAdminActive = { throw SecurityException() }, lockNow = { locks++ })
        assertEquals(SleepResult.NeedsSetup, controller.sleep())
        assertEquals(0, locks)
    }

    @Test
    fun activeAdminLocks() {
        val controller = PowerController(isAdminActive = { true }, lockNow = { locks++ })
        assertEquals(SleepResult.Locked, controller.sleep())
        assertEquals(1, locks)
    }

    @Test
    fun revokedAdminDuringLockNeedsSetup() {
        val controller = PowerController(isAdminActive = { true }, lockNow = { throw SecurityException() })
        assertEquals(SleepResult.NeedsSetup, controller.sleep())
    }
}
