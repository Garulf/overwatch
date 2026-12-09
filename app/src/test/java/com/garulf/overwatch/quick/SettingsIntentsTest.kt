package com.garulf.overwatch.quick

import android.content.ActivityNotFoundException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsIntentsTest {
    @Test
    fun startsTheFirstCandidateThatResolves() {
        val started = mutableListOf<String>()
        val ok = startFirstAvailable(listOf("wifi", "all")) { started += it }
        assertTrue(ok)
        assertEquals(listOf("wifi"), started)
    }

    @Test
    fun fallsBackWhenTheFirstIsMissing() {
        val started = mutableListOf<String>()
        val ok = startFirstAvailable(listOf("wifi", "all")) {
            if (it == "wifi") throw ActivityNotFoundException()
            started += it
        }
        assertTrue(ok)
        assertEquals(listOf("all"), started)
    }

    @Test
    fun reportsFailureWhenNothingResolvesInsteadOfCrashing() {
        assertFalse(startFirstAvailable(listOf("wifi", "all")) { throw ActivityNotFoundException() })
    }

    @Test
    fun fallsBackWhenTheFirstIsNotPermitted() {
        val started = mutableListOf<String>()
        val ok = startFirstAvailable(listOf("wifi", "all")) {
            if (it == "wifi") throw SecurityException("not exported")
            started += it
        }
        assertTrue(ok)
        assertEquals(listOf("all"), started)
    }

    @Test
    fun reportsFailureWhenEveryCandidateIsDenied() {
        assertFalse(startFirstAvailable(listOf("wifi", "all")) { throw SecurityException("denied") })
    }
}
