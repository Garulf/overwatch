package com.garulf.overwatch.profile

import android.app.Application
import android.os.UserManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class UserSwitchTransitionTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val users = shadowOf(requireNotNull(app.getSystemService(UserManager::class.java)))
    private var inputs: RemoteInputs? = RemoteInputs(true, setOf(12))

    private fun TestScope.transition(): UserSwitchTransition {
        val transition = UserSwitchTransition(app, { currentTime }, { inputs })
        backgroundScope.launch { transition.monitor(StandardTestDispatcher(testScheduler)) }
        return transition
    }

    @Test fun coldHomeWaitsThroughTheOldConnectionAndAdapterRestartUntilTheRemoteReturns() = runTest {
        users.setUserForeground(false)
        transition().expectArrival(intArrayOf(12))
        val home = transition()
        home.onResume()
        assertNull(home.state.value)
        users.setUserForeground(true)
        home.onResume()
        advanceTimeBy(500)
        assertTrue(home.state.value!!.reconnecting)
        inputs = RemoteInputs(false, emptySet())
        advanceTimeBy(500)
        inputs = RemoteInputs(true, emptySet())
        advanceTimeBy(5_000)
        assertTrue(home.state.value!!.reconnecting)
        inputs = RemoteInputs(true, setOf(12))
        advanceTimeBy(200)
        assertNull(home.state.value)
        home.onResume()
        assertNull(home.state.value)
    }

    @Test fun warmHomeRecognizesANewInputEvenIfItMissedTheDisconnect() = runTest {
        val home = transition()
        users.setUserForeground(true)
        home.onResume()
        assertNull(home.state.value)
        home.expectArrival(intArrayOf(4))
        home.onResume()
        assertTrue(home.state.value!!.reconnecting)
        runCurrent()
        assertNull(home.state.value)
    }

    @Test fun unchangedReadySnapshotSettlesWithoutRequiringADisconnect() = runTest {
        val home = transition()
        users.setUserForeground(true)
        home.expectArrival(intArrayOf(12))
        home.onResume()
        advanceTimeBy(2_500)
        assertNull(home.state.value)
    }

    @Test fun withoutAPhysicalRemoteTheAdapterAloneIsEnough() = runTest {
        val home = transition()
        users.setUserForeground(true)
        inputs = RemoteInputs(false, emptySet())
        home.expectArrival(intArrayOf())
        home.onResume()
        advanceTimeBy(3_000)
        assertTrue(home.state.value!!.reconnecting)
        inputs = RemoteInputs(true, emptySet())
        advanceTimeBy(200)
        assertNull(home.state.value)
    }

    @Test fun timeoutIncludesTimeSpentInTheSystemHandoff() = runTest {
        val home = transition()
        users.setUserForeground(true)
        inputs = RemoteInputs(true, emptySet())
        home.expectArrival(intArrayOf(12))
        advanceTimeBy(8_000)
        home.onResume()
        advanceTimeBy(6_999)
        assertTrue(home.state.value!!.reconnecting)
        advanceTimeBy(2)
        assertNull(home.state.value)
    }

    @Test fun skipsExpiredRebootedAndDisabledBluetoothArrivals() = runTest {
        users.setUserForeground(true)
        val home = transition()
        home.expectArrival(intArrayOf(12))
        advanceTimeBy(16_000)
        home.onResume()
        assertNull(home.state.value)
        home.expectArrival(intArrayOf(12))
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 7)
        home.onResume()
        assertNull(home.state.value)
        inputs = RemoteInputs(false, emptySet())
        val outgoing = transition()
        home.expectArrival(outgoing.depart())
        home.onResume()
        assertNull(home.state.value)
    }

    @Test fun everyArrivalIsNewAndOutlivesTheProcess() = runTest {
        users.setUserForeground(true)
        val home = transition()
        val before = home.arrival.value
        advanceTimeBy(1_000)
        home.expectArrival(intArrayOf(12))
        val first = home.arrival.value
        assertNotEquals(before, first)
        home.onResume()
        assertEquals(first, home.arrival.value)
        assertEquals(first, transition().arrival.value)

        advanceTimeBy(1_000)
        home.expectArrival(null)
        assertNotEquals(first, home.arrival.value)
        assertEquals(home.arrival.value, transition().arrival.value)
    }

    @Test fun leavingIsNotAnArrival() = runTest {
        val home = transition()
        val before = home.arrival.value
        advanceTimeBy(1_000)
        home.depart()
        home.cancelDeparture()
        assertEquals(before, home.arrival.value)
    }

    @Test fun failedOrInterruptedDepartureReleasesThePicker() = runTest {
        val home = transition()
        assertEquals(setOf(12), home.depart()!!.toSet())
        assertFalse(home.state.value!!.reconnecting)
        home.cancelDeparture()
        assertNull(home.state.value)
        inputs = null
        assertNull(home.depart())
        advanceTimeBy(15_001)
        assertNull(home.state.value)
    }
}
