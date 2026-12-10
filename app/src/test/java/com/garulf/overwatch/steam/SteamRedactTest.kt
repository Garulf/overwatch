package com.garulf.overwatch.steam

import org.junit.Assert.assertEquals
import org.junit.Test

class SteamRedactTest {
    private val key = SteamApiKey("00000000000000000000000000000000")

    @Test
    fun replacesKey() {
        assertEquals("GET /x?key=***&a=1", redactSteam("GET /x?key=${key.value}&a=1", key))
    }

    @Test
    fun nullKeyLeavesTextAlone() {
        assertEquals("abc", redactSteam("abc", null))
    }
}
