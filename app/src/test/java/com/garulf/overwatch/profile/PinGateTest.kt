package com.garulf.overwatch.profile

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PinGateTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scopes = mutableListOf<CoroutineScope>()
    private val fixture = "pbkdf2-sha256\$10000\$AQIDBAUGBwgJCgsMDQ4PEA\$s+XxWKzEMmVhQgG/QA8ewfWpR5xshANaHnOTCi8IigY"
    private val kid = ProfileId("p00000001")
    private val hasher = PinHasher(iterations = 10_000)

    private var now = 1_000_000L
    private var storedHash: String? = fixture
    private var hashLookups = 0
    private val saved = mutableListOf<String>()

    @After
    fun cancelScopes() = scopes.forEach { it.cancel() }

    private fun newScope() = CoroutineScope(SupervisorJob() + Dispatchers.Default).also(scopes::add)

    private fun session(scope: CoroutineScope = newScope()) = ProfileSession(
        dataStore = PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(folder.root, "session.preferences_pb") }),
        profiles = flowOf(listOf(OWNER_SEED)),
        scope = scope,
    )

    private fun gate(
        session: ProfileSession = session(),
        pinHasher: PinHasher = hasher,
        lookupDelayMs: Long = 0,
    ) = PinGate(
        hasher = pinHasher,
        session = session,
        pinHashOf = { delay(lookupDelayMs); hashLookups++; storedHash },
        savePinHash = { _, hash -> saved += hash },
        clock = { now },
        compute = Dispatchers.Default,
    )

    private suspend fun PinGate.wrong(times: Int) = repeat(times) { check(kid, "0000") }

    @Test
    fun noPinIsOk() = runBlocking {
        storedHash = null
        assertEquals(PinCheck.Ok, gate().check(kid, "0000"))
    }

    @Test
    fun rightPinOkAndResets() = runBlocking {
        val session = session()
        val gate = gate(session)
        gate.wrong(3)
        assertEquals(PinFailures(3, now), session.failures(kid))
        assertEquals(PinCheck.Ok, gate.check(kid, "1234"))
        assertNull(session.failures(kid))
    }

    @Test
    fun fifthWrongLocks30s() = runBlocking {
        val gate = gate()
        repeat(4) { assertEquals(PinCheck.Wrong, gate.check(kid, "0000")) }
        assertEquals(PinCheck.Locked(now + 30_000), gate.check(kid, "0000"))
    }

    @Test
    fun lockedSkipsHashing() = runBlocking {
        val gate = gate()
        gate.wrong(5)
        val lookups = hashLookups
        assertEquals(PinCheck.Locked(now + 30_000), gate.check(kid, "1234"))
        assertEquals(lookups, hashLookups)
    }

    @Test
    fun lockDoubles() = runBlocking {
        val gate = gate()
        gate.wrong(5)
        now += 30_000
        assertEquals(PinCheck.Locked(now + 60_000), gate.check(kid, "0000"))
    }

    @Test
    fun lockCapsAt15Min() = runBlocking {
        val session = session()
        session.setFailures(kid, PinFailures(9, now - 1))
        assertEquals(PinCheck.Locked(now + 900_000), gate(session).check(kid, "0000"))
        assertEquals(900_000L, lockoutMs(40))
        assertEquals(0L, lockoutMs(4))
    }

    @Test
    fun overlappingChecksEachCountAsAFailure() = runBlocking {
        val session = session()
        val gate = gate(session, lookupDelayMs = 100)

        List(2) { async { gate.check(kid, "0000") } }.awaitAll()

        assertEquals(2, session.failures(kid)?.count)
    }

    @Test
    fun lockClampedAfterClockJump() = runBlocking {
        val session = session()
        session.setFailures(kid, PinFailures(5, now + 10L * 24 * 3_600_000))
        assertEquals(PinCheck.Locked(now + 30_000), gate(session).check(kid, "1234"))
    }

    @Test
    fun lockSurvivesRestart() = runBlocking {
        val first = newScope()
        gate(session(first)).wrong(5)
        first.coroutineContext[kotlinx.coroutines.Job]!!.cancelAndJoin()

        assertEquals(PinCheck.Locked(now + 30_000), gate(session(newScope())).check(kid, "1234"))
    }

    @Test
    fun rehashOnSuccessWhenIterationsChanged() = runBlocking {
        val gate = gate(pinHasher = PinHasher(iterations = 12_000))
        assertEquals(PinCheck.Ok, gate.check(kid, "1234"))
        assertEquals(1, saved.size)
        assertTrue(saved.single(), saved.single().startsWith("pbkdf2-sha256\$12000\$"))
        assertTrue(PinHasher(iterations = 12_000).verify("1234", saved.single()))
    }

    @Test
    fun noRehashWhenIterationsMatch() = runBlocking {
        assertEquals(PinCheck.Ok, gate().check(kid, "1234"))
        assertTrue(saved.isEmpty())
    }

    @Test
    fun lockMessages() {
        assertEquals("Too many tries. Try again in 30 s.", lockMessage(untilMs = now + 29_001, nowMs = now))
        assertEquals("Too many tries. Try again in 2 min.", lockMessage(untilMs = now + 61_000, nowMs = now))
    }
}
