package com.garulf.overwatch.power

import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SleepTimerTest {
    private val other = ProfileId("other")
    private val viewer = MutableStateFlow<ProfileId?>(OWNER_PROFILE)
    private var admin = true
    private var foreground = true
    private var locks = 0
    private val stopped = mutableListOf<ProfileId>()

    private fun TestScope.timer() = SleepTimer(
        backgroundScope, viewer, PowerController({ admin }, { locks++ }),
        activeProfile = { viewer.value.takeIf { foreground } },
        elapsed = { currentTime },
        onSleep = { stopped += it },
    )

    @Test
    fun extendingAddsToTheDeadlineAndOnlySleepsOnce() = runTest {
        val timer = timer()
        assertTrue(timer.start(OWNER_PROFILE, 15))
        advanceTimeBy(90_000)
        assertEquals(14L, timer.countdown.value?.minutesLeft)
        assertTrue(timer.extend(OWNER_PROFILE))
        assertEquals(29L, timer.countdown.value?.minutesLeft)
        advanceTimeBy(28 * 60_000L + 29_999)
        assertEquals(0, locks)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(1, locks)
        assertEquals(listOf(OWNER_PROFILE), stopped)
        assertNull(timer.countdown.value)
    }

    @Test
    fun replacingAndCancellingLeaveNoEarlierAlarm() = runTest {
        val timer = timer()
        timer.start(OWNER_PROFILE, 15)
        timer.start(OWNER_PROFILE, 30)
        advanceTimeBy(16 * 60_000L)
        assertEquals(0, locks)
        timer.cancel(OWNER_PROFILE)
        advanceTimeBy(30 * 60_000L)
        assertNull(timer.countdown.value)
        assertEquals(0, locks)
    }

    @Test
    fun aDifferentViewerOrScreenOffDisarmsEvenAfterReturning() = runTest {
        val timer = timer()
        for (away in listOf(other, null)) {
            timer.start(OWNER_PROFILE, 15)
            viewer.value = away
            runCurrent()
            assertNull(timer.countdown.value)
            viewer.value = OWNER_PROFILE
            runCurrent()
            advanceTimeBy(16 * 60_000L)
        }
        assertEquals(0, locks)
        assertTrue(stopped.isEmpty())
    }

    @Test
    fun staleControlsCannotChangeAnotherProfilesTimer() = runTest {
        val timer = timer()
        assertTrue(timer.start(OWNER_PROFILE, 30))
        assertFalse(timer.start(other, 15))
        assertFalse(timer.extend(other))
        timer.cancel(other)
        assertEquals(30L, timer.countdown.value?.minutesLeft)
    }

    @Test
    fun missingOrRevokedAdminNeverStopsPlayback() = runTest {
        val timer = timer()
        admin = false
        assertEquals(SLEEP_SETUP_MESSAGE, timer.unavailableReason(OWNER_PROFILE))
        assertFalse(timer.start(OWNER_PROFILE, 15))
        assertNull(timer.countdown.value)
        admin = true
        timer.start(OWNER_PROFILE, 15)
        admin = false
        advanceTimeBy(16 * 60_000L)
        assertEquals(0, locks)
        assertTrue(stopped.isEmpty())
        assertNull(timer.countdown.value)
    }

    @Test
    fun backgroundAndroidUserCannotSleepTheTv() = runTest {
        val timer = timer()
        timer.start(OWNER_PROFILE, 15)
        foreground = false
        advanceTimeBy(16 * 60_000L)
        assertEquals(0, locks)
        assertTrue(stopped.isEmpty())
        assertNull(timer.countdown.value)
    }

    @Test
    fun aNewProcessStartsDisarmed() = runTest {
        val session = TestScope(testScheduler)
        val previous = session.timer()
        previous.start(OWNER_PROFILE, 15)
        session.backgroundScope.cancel()
        val fresh = timer()
        assertNull(fresh.countdown.value)
        advanceTimeBy(16 * 60_000L)
        assertEquals(0, locks)
        assertTrue(stopped.isEmpty())
    }

    @Test
    fun sleepingNowDisarmsTheCountdown() = runTest {
        val timer = timer()
        timer.start(OWNER_PROFILE, 15)
        assertEquals(SleepResult.Locked, timer.sleepNow())
        assertNull(timer.countdown.value)
        advanceTimeBy(16 * 60_000L)
        assertEquals(1, locks)
    }
}
