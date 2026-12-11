package com.garulf.overwatch.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HowInfoTest {
    @Test
    fun playableHowIsAPlaysItemWithACapitalFirstLetter() {
        assertEquals(InfoStat("PLAYS", "In the Plex app"), howInfo("in the Plex app", enabled = true))
        assertEquals(InfoStat("PLAYS", "On Albedo via Moonlight"), howInfo("on Albedo via Moonlight", enabled = true))
    }

    @Test
    fun alreadyCapitalisedHowIsKept() {
        assertEquals(
            InfoStat("PLAYS", "Steam Big Picture on Albedo via Moonlight"),
            howInfo("Steam Big Picture on Albedo via Moonlight", enabled = true),
        )
    }

    @Test
    fun disabledButtonExplainsItselfAsStatus() {
        assertEquals(
            InfoStat("STATUS", "Pair with Albedo in Settings to stream it."),
            howInfo("Pair with Albedo in Settings to stream it.", enabled = false),
        )
    }

    @Test
    fun emptyHowShowsNoItem() {
        assertNull(howInfo("", enabled = true))
        assertNull(howInfo("", enabled = false))
    }
}
