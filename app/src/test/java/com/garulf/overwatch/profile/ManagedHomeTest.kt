package com.garulf.overwatch.profile

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ManagedHomeTest {
    private class Home : ManagedHome {
        override var hasTvSetup = true
        override var inBackground = true
        override var userSetupComplete = true
        override var setupComplete = false
        override var setupHidden = false
        var failAfterShow = false
        var failHiding = false
        var resolves = true
        val events = mutableListOf<String>()

        override fun showSetup() {
            events += "show"
            setupHidden = false
            check(!failAfterShow)
        }

        override fun hideSetup() {
            events += "hide"
            check(!failHiding)
            setupHidden = true
        }

        override fun resolvesToOverwatch(): Boolean {
            events += "resolve"
            return resolves
        }
    }

    @Test
    fun existingUserRestoresSetupOnlyUntilTheFlagAppears() = runTest {
        val home = Home().apply { setupHidden = true }
        launch {
            delay(350)
            assertFalse(home.setupHidden)
            home.setupComplete = true
        }
        assertTrue(home.prepareHome())
        assertTrue(home.setupHidden)
        assertEquals(listOf("show", "hide", "resolve"), home.events)
        assertTrue(home.prepareHome())
        assertEquals(listOf("show", "hide", "resolve", "resolve"), home.events)
    }

    @Test
    fun interruptedRepairRestoresHiddenStateEvenAfterTheFlagWasSet() = runTest {
        val home = Home().apply { setupComplete = true }
        assertTrue(home.prepareHome())
        assertTrue(home.setupHidden)
        assertEquals(0L, testScheduler.currentTime)
        assertEquals(listOf("hide", "resolve"), home.events)
    }

    @Test
    fun neverExposesSetupForAnActiveOrUnprovisionedUser() = runTest {
        val home = Home().apply {
            setupHidden = true
            inBackground = false
        }
        assertFalse(home.prepareHome())
        home.inBackground = true
        home.userSetupComplete = false
        assertFalse(home.prepareHome())
        assertEquals(listOf("resolve", "resolve"), home.events)
    }

    @Test
    fun repairStopsIfTheUserComesToTheForeground() = runTest {
        val home = Home().apply { setupHidden = true }
        launch {
            delay(150)
            home.inBackground = false
        }
        assertFalse(home.prepareHome())
        assertEquals(200L, testScheduler.currentTime)
        assertEquals(listOf("show", "hide", "resolve"), home.events)
    }

    @Test
    fun policyErrorAfterUnhidingStillRunsCleanup() = runTest {
        val home = Home().apply {
            setupHidden = true
            failAfterShow = true
        }
        val error = runCatching { home.prepareHome() }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertTrue(home.setupHidden)
        assertEquals(listOf("show", "hide"), home.events)
    }

    @Test
    fun cannotProceedIfSetupCouldNotBeHiddenAgain() = runTest {
        val home = Home().apply {
            setupHidden = true
            failHiding = true
        }
        val error = runCatching { home.prepareHome() }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertEquals(listOf("show", "hide"), home.events)
    }

    @Test
    fun firstBootGivesSetupTimeToFinishBeforeHidingIt() = runTest {
        val home = Home()
        launch {
            delay(500)
            home.events += "boot"
            home.setupComplete = true
        }
        assertTrue(home.prepareHome())
        assertEquals(listOf("boot", "hide", "resolve"), home.events)
    }

    @Test
    fun timeoutStillHidesSetupAndChecksHome() = runTest {
        val home = Home()
        assertFalse(home.prepareHome())
        assertEquals(3_000L, testScheduler.currentTime)
        assertEquals(listOf("hide", "resolve"), home.events)
    }

    @Test
    fun cancellationStillHidesSetup() = runTest {
        val home = Home()
        val preparing = launch { home.prepareHome() }
        delay(1)
        preparing.cancelAndJoin()
        assertEquals(listOf("hide"), home.events)
    }

    @Test
    fun devicesWithoutGoogleTvSetupJustCheckHome() = runTest {
        val home = Home().apply { hasTvSetup = false }
        assertTrue(home.prepareHome())
        assertEquals(0L, testScheduler.currentTime)
        assertEquals(listOf("resolve"), home.events)
    }

    @Test
    fun wrongHomePreventsAffiliationEvenWithSetupComplete() = runTest {
        val home = Home().apply {
            setupComplete = true
            resolves = false
        }
        val error = runCatching { home.prepareHome() }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertEquals(listOf("hide", "resolve"), home.events)
    }
}
