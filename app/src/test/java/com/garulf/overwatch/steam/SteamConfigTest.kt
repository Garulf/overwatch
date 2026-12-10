package com.garulf.overwatch.steam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SteamConfigTest {
    @Test
    fun keyAcceptsHexAndUppercases() {
        assertEquals(
            SteamApiKey("ABCDEF0123456789ABCDEF0123456789"),
            parseSteamApiKey(" abcdef0123456789abcdef0123456789 "),
        )
    }

    @Test
    fun keyRejectsWrongLength() {
        assertNull(parseSteamApiKey("ABCDEF0123456789ABCDEF012345678"))
        assertNull(parseSteamApiKey("ABCDEF0123456789ABCDEF01234567890"))
        assertNull(parseSteamApiKey(""))
    }

    @Test
    fun keyRejectsNonHex() {
        assertNull(parseSteamApiKey("GBCDEF0123456789ABCDEF0123456789"))
    }

    @Test
    fun keyToStringRedacts() {
        val text = SteamApiKey("ABCDEF0123456789ABCDEF0123456789").toString()
        assertEquals("SteamApiKey(***)", text)
        assertFalse(text.contains("ABCDEF"))
    }

    @Test
    fun steamIdAccepts17Digits() {
        assertEquals("76561198000000001", parseSteamId("76561198000000001"))
    }

    @Test
    fun steamIdRejectsOtherPrefix() {
        assertNull(parseSteamId("12345678901234567"))
        assertNull(parseSteamId("7656119800000000"))
    }
}
