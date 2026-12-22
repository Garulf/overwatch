package com.garulf.overwatch.stream

import android.content.Context
import android.net.wifi.WifiManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowWifiManager

@RunWith(RobolectricTestRunner::class)
class StreamWifiLocksTest {
    private val wifi = ApplicationProvider.getApplicationContext<Context>().getSystemService(WifiManager::class.java)
    private val locks = StreamWifiLocks(wifi)
    private val held get() = shadowOf(wifi).activeLockCount

    @Test
    fun holdsBothLocksUntilReleased() {
        locks.acquire()
        assertEquals(2, held)
        locks.release()
        assertEquals(0, held)
    }

    @Test
    fun oneReleaseUndoesRepeatedAcquires() {
        locks.acquire()
        locks.acquire()
        locks.release()
        assertEquals(0, held)
    }

    @Test
    fun releasingWithoutHoldingDoesNothing() {
        locks.release()
        assertEquals(0, held)
    }

    @Test
    fun canBeHeldAgainAfterARelease() {
        locks.acquire()
        locks.release()
        locks.acquire()
        assertEquals(2, held)
    }

    @Test
    @Config(shadows = [RefusedWifiLock::class])
    fun aRefusedLockDoesNotStopTheStream() {
        locks.acquire()
        locks.release()
        assertEquals(0, held)
    }
}

@Implements(WifiManager.WifiLock::class)
class RefusedWifiLock : ShadowWifiManager.ShadowWifiLock() {
    @Implementation
    override fun acquire() {
        throw SecurityException("refused")
    }
}
