package com.garulf.overwatch.web

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PinCheck
import com.garulf.overwatch.profile.PinChecker
import com.garulf.overwatch.profile.PinGate
import com.garulf.overwatch.profile.PinHasher
import com.garulf.overwatch.profile.ProfileSession
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OwnerUnlocksTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var now = 1_000_000L
    private var ownerHasPin = true
    private val pins = PinChecker { _, pin -> if (pin == "1234") PinCheck.Ok else PinCheck.Wrong }

    @After
    fun cancelScope() = scope.cancel()

    private fun unlocks(checker: PinChecker = pins) = OwnerUnlocks(checker, { ownerHasPin }, { now }, idleMs = 600_000)

    @Test
    fun unlockWithRightPin() = runBlocking {
        val unlocks = unlocks()
        assertFalse(unlocks.isUnlocked("ph1"))
        assertEquals(PinCheck.Wrong, unlocks.unlock("ph1", "0000"))
        assertFalse(unlocks.isUnlocked("ph1"))
        assertEquals(PinCheck.Ok, unlocks.unlock("ph1", "1234"))
        assertTrue(unlocks.isUnlocked("ph1"))
        assertFalse(unlocks.isUnlocked("ph2"))
    }

    @Test
    fun unlockExpiresAfterIdle() = runBlocking {
        val unlocks = unlocks()
        unlocks.unlock("ph1", "1234")
        now += 600_001
        assertFalse(unlocks.isUnlocked("ph1"))
    }

    @Test
    fun activityExtendsUnlock() = runBlocking {
        val unlocks = unlocks()
        unlocks.unlock("ph1", "1234")
        now += 500_000
        assertTrue(unlocks.isUnlocked("ph1"))
        now += 500_000
        assertTrue(unlocks.isUnlocked("ph1"))
    }

    @Test
    fun lockClearsUnlock() = runBlocking {
        val unlocks = unlocks()
        unlocks.unlock("ph1", "1234")
        unlocks.lock("ph1")
        assertFalse(unlocks.isUnlocked("ph1"))
    }

    @Test
    fun noOwnerPinMeansUnlocked() = runBlocking {
        ownerHasPin = false
        val unlocks = unlocks()
        assertTrue(unlocks.isUnlocked("ph1"))
        assertFalse(unlocks.hasPinUnlock("ph1"))
    }

    @Test
    fun webFailuresCountTowardTvLockout() = runBlocking {
        val session = ProfileSession(
            dataStore = PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(folder.root, "session.preferences_pb") }),
            profiles = flowOf(listOf(OWNER_SEED)),
            scope = scope,
        )
        val hasher = PinHasher(iterations = 10_000)
        val stored = hasher.hash("1234")
        val gate = PinGate(hasher, session, { stored }, { _, _ -> }, { now }, Dispatchers.Default)
        val unlocks = OwnerUnlocks(gate, { true }, { now })
        repeat(5) { unlocks.unlock("ph1", "0000") }
        assertTrue(gate.check(OWNER_SEED.id, "1234") is PinCheck.Locked)
    }

    @Test
    fun unlockWithoutOwnerPinRecordsNothing() = runBlocking {
        val unlocks = unlocks()
        ownerHasPin = false
        unlocks.unlock("ph1", "1234")
        ownerHasPin = true
        assertFalse(unlocks.isUnlocked("ph1"))
    }

    @Test
    fun lockAllLocksEveryPhone() = runBlocking {
        val unlocks = unlocks()
        unlocks.unlock("ph1", "1234")
        unlocks.unlock("ph2", "1234")
        unlocks.lockAll()
        assertFalse(unlocks.isUnlocked("ph1"))
        assertFalse(unlocks.isUnlocked("ph2"))
    }

    @Test
    fun pinChangeWhileStoppedLocksPhones() = runBlocking {
        val unlocks = unlocks()
        val pinChanges = MutableSharedFlow<Unit>()
        unlocks.lockOn(pinChanges, scope)
        unlocks.unlock("ph1", "1234")
        withTimeout(3_000) { pinChanges.subscriptionCount.first { it > 0 } }
        pinChanges.emit(Unit)
        withTimeout(3_000) { while (unlocks.isUnlocked("ph1")) delay(10) }
        assertFalse(unlocks.isUnlocked("ph1"))
    }
}
