package com.garulf.overwatch.home

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemoteBatteryTest {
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
        assertNull(battery.levelFor("A"))
        assertEquals(0, reads)
        allowed = true
        assertEquals(1, battery.levelFor("A"))
        allowed = false
        assertEquals(emptyMap<String, Int>(), battery.cachedLevels())
        assertNull(battery.levelFor("A"))
        allowed = true
        assertEquals(2, battery.levelFor("A"))
    }

    @Test
    fun isolatesDeviceCachesAndRefreshesOnExpiry() = runTest {
        var now = 0L
        var reads = 0
        val battery = RemoteBattery({ true }, { now }) { ++reads }
        assertEquals(1, battery.levelFor("A"))
        now = 599_999L
        assertEquals(1, battery.levelFor("A"))
        now++
        assertEquals(2, battery.levelFor("A"))
        assertEquals(3, battery.levelFor("B"))
        assertEquals(mapOf("A" to 2, "B" to 3), battery.cachedLevels())
        assertEquals(2, battery.levelFor("A"))
    }

    @Test
    fun retriesUnavailableReadingWithoutRapidReconnects() = runTest {
        var now = 0L
        var reads = 0
        val battery = RemoteBattery({ true }, { now }) { if (++reads == 1) null else 70 }
        assertNull(battery.levelFor("A"))
        now = 30_000L
        assertNull(battery.levelFor("A"))
        now = 60_000L
        assertEquals(70, battery.levelFor("A"))
        assertEquals(2, reads)
    }
}
