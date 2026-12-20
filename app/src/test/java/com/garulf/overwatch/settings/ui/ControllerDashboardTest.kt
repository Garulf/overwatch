package com.garulf.overwatch.settings.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ControllerDashboardTest {
    @Test fun playerNumbersRespectAndroidAssignments() {
        val pads = assignPlayers(listOf(Pad(9, "Wireless", 0, 80), Pad(3, "Wired", 1, null)))
        assertEquals(listOf(3, 9), pads.map { it.id })
        assertEquals(listOf(1, 2), pads.map { it.player })
    }
}
