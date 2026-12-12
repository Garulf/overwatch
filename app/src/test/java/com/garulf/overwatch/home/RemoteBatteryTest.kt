package com.garulf.overwatch.home

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemoteBatteryTest {
    @Test
    fun matchesOnlyTheConnectedInputRemote() {
        assertEquals(1, matchingRemote("Onn-Remote Keyboard", listOf("Headphones", "Onn-Remote", null)))
        assertNull(matchingRemote("Onn-Remote Keyboard", listOf("Other-Remote", null)))
        assertNull(matchingRemote("Onn-Remote Keyboard", listOf("Onn-Remote", "ONN-REMOTE")))
        assertNull(matchingRemote("", listOf("")))
    }

    @Test
    fun rejectsMalformedOrUnavailableLevels() {
        assertEquals(0, remoteBatteryLevel(byteArrayOf(0)))
        assertEquals(100, remoteBatteryLevel(byteArrayOf(100)))
        assertNull(remoteBatteryLevel(byteArrayOf(-1)))
        assertNull(remoteBatteryLevel(byteArrayOf(101)))
        assertNull(remoteBatteryLevel(byteArrayOf(12, 34)))
        assertNull(remoteBatteryLevel(null))
    }

    @Test
    fun refusesReadsAndDropsCacheWhenPermissionIsRevoked() = runTest {
        var allowed = false
        var reads = 0
        val battery = RemoteBattery({ allowed }, { 0L }) { ++reads }
        assertNull(battery.levelFor(4, "Remote"))
        assertEquals(0, reads)
        allowed = true
        assertEquals(1, battery.levelFor(4, "Remote"))
        allowed = false
        assertNull(battery.levelFor(4, "Remote"))
        allowed = true
        assertEquals(2, battery.levelFor(4, "Remote"))
    }

    @Test
    fun refreshesOnReconnectAndExpiryWithoutFlickering() = runTest {
        var now = 0L
        var reads = 0
        val battery = RemoteBattery({ true }, { now }) { ++reads }
        assertEquals(1, battery.levelFor(4, "Remote"))
        now = 599_999L
        assertEquals(1, battery.levelFor(4, "Remote") { error("Cached level should stay visible") })
        now++
        assertEquals(2, battery.levelFor(4, "Remote"))
        assertEquals(3, battery.levelFor(5, "Remote"))
    }

    @Test
    fun retriesUnavailableReadingWithoutRapidReconnects() = runTest {
        var now = 0L
        var reads = 0
        val battery = RemoteBattery({ true }, { now }) { if (++reads == 1) null else 70 }
        assertNull(battery.levelFor(4, "Remote"))
        now = 30_000L
        assertNull(battery.levelFor(4, "Remote"))
        now = 60_000L
        assertEquals(70, battery.levelFor(4, "Remote"))
        assertEquals(2, reads)
    }
}
