package com.garulf.overwatch.gamestream

import com.garulf.overwatch.backup.dataStore
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private class RecordingHost(initial: GameHostConfig?, val pairingPresent: suspend () -> Boolean = { false }) : GameHost {
    val events = mutableListOf<String>()
    override val config = MutableStateFlow(initial)
    override val state = MutableStateFlow<HostState>(HostState.NotSetUp)
    override val apps: Flow<List<HostApp>?> = MutableStateFlow(null)
    override val canWake: StateFlow<Boolean> = MutableStateFlow(false)
    override suspend fun check(): HostState = state.value
    var refreshGate: CompletableDeferred<Unit>? = null
    override suspend fun refreshApps(maxAgeMs: Long) {
        events += "refreshApps($maxAgeMs)"
        refreshGate?.await()
    }
    override suspend fun wakeAndWait(timeoutMs: Long, pollMs: Long) = false
    override suspend fun wakeOnly() = false
    override fun startPolling(owner: Any) = Unit
    override fun stopPolling(owner: Any) = Unit
    override suspend fun forgetApps() { events += "forgetApps(pairingPresent=${pairingPresent()})" }
    override suspend fun appArt(hostId: String, appId: String): ByteArray? = null
    override suspend fun stopGame() = false
}

@OptIn(ExperimentalCoroutinesApi::class)
class PairingFlowTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val oldPairing = Pairing("old-host", "old-pem")
    private val configured = GameHostConfig("192.168.1.20")
    private val store by lazy { PairingStore(dataStore(folder.root, "pairing"), { identity }) }

    private class Env(val host: RecordingHost, val flow: PairingFlow, val saved: MutableList<GameHostConfig?>) {
        var now = 0L

        suspend fun settled(): PairingState = flow.state.first { it !is PairingState.Connecting && it !is PairingState.ShowPin }
    }

    private fun TestScope.env(
        api: GameStreamApi,
        initial: GameHostConfig? = configured,
        pin: String = "1234",
    ): Env {
        val host = RecordingHost(initial) { store.pairing.first() != null }
        val saved = mutableListOf<GameHostConfig?>()
        lateinit var env: Env
        val flow = PairingFlow(
            pairing = GameStreamPairing(api, { identity }),
            store = store,
            host = host,
            updateHost = { transform ->
                host.events += "updateHost(pairingSaved=${store.pairing.first() != null})"
                val next = transform(host.config.value)
                host.config.value = next
                saved += next
            },
            scope = this,
            newPin = { pin },
            clock = { env.now },
        )
        env = Env(host, flow, saved)
        return env
    }

    @Test
    fun showsPinThenPaired() = runTest {
        val gate = CompletableDeferred<Unit>()
        val fake = FakePairingHost(holdAtPinWait = gate)
        val e = env(fake)
        e.flow.start()
        assertEquals(PairingState.Connecting, e.flow.state.value)
        runCurrent()
        fake.enteredPinWait.await()
        assertEquals(PairingState.ShowPin("1234", "192.168.1.20"), e.flow.state.value)
        gate.complete(Unit)
        assertEquals(PairingState.Paired("testhost"), e.settled())
        assertEquals(FakePairingHost.UNIQUE_ID, store.pairing.first()?.hostUniqueId)
        val config = e.host.config.value!!
        assertEquals("testhost", config.name)
        assertEquals(FakePairingHost.UNIQUE_ID, config.uniqueId)
        assertEquals("00:11:22:33:44:55", config.mac)
        assertEquals(47984, config.httpsPort)
        assertEquals(listOf("updateHost(pairingSaved=true)", "refreshApps(0)"), e.host.events)
    }

    @Test
    fun pairedShowsWithoutWaitingForTheAppList() = runTest {
        val e = env(FakePairingHost())
        e.host.refreshGate = CompletableDeferred()
        e.flow.start()
        assertEquals(PairingState.Paired("testhost"), e.settled())
        assertEquals(listOf("updateHost(pairingSaved=true)", "refreshApps(0)"), e.host.events)
        e.host.refreshGate?.complete(Unit)
    }

    @Test
    fun wrongPinFailsNothingSaved() = runTest {
        val e = env(FakePairingHost(pin = "9999"))
        e.flow.start()
        assertEquals(PairingState.Failed("Wrong PIN. Try again."), e.settled())
        assertNull(store.pairing.first())
        assertTrue(e.saved.isEmpty())
        assertTrue(e.host.events.isEmpty())
    }

    @Test
    fun failedRepairKeepsOldPairing() = runTest {
        store.savePairing(oldPairing)
        val fake = FakePairingHost()
        val failing = object : GameStreamApi by fake {
            override suspend fun pair(host: GameHostConfig, params: List<Pair<String, String>>, httpsWith: Pairing?, waitForPin: Boolean): PairResponse =
                throw GameStreamStatusException(500)
        }
        val e = env(failing, initial = configured.copy(name = "testhost"))
        e.flow.start()
        assertEquals(PairingState.Failed("Pairing with testhost failed."), e.settled())
        assertEquals(oldPairing, store.pairing.first())
        assertTrue(e.saved.isEmpty())
    }

    @Test
    fun unreachableFails() = runTest {
        val e = env(FakePairingHost(reachable = false))
        e.flow.start()
        assertEquals(PairingState.Failed("Couldn't reach 192.168.1.20. Is it awake?"), e.settled())
        assertNull(store.pairing.first())
    }

    @Test
    fun dropAfterThePinWaitSaysTimedOut() = runTest {
        val fake = FakePairingHost()
        lateinit var nowAtDrop: () -> Unit
        val dropping = object : GameStreamApi by fake {
            override suspend fun pair(host: GameHostConfig, params: List<Pair<String, String>>, httpsWith: Pairing?, waitForPin: Boolean): PairResponse {
                if (!waitForPin) return fake.pair(host, params, httpsWith, waitForPin)
                nowAtDrop()
                throw IOException("timeout")
            }
        }
        val e = env(dropping)
        nowAtDrop = { e.now = 180_000 }
        e.flow.start()
        assertEquals(PairingState.Failed("Pairing with 192.168.1.20 timed out. Try again."), e.settled())
    }

    @Test
    fun cancelDuringPinSavesNothing() = runTest {
        val gate = CompletableDeferred<Unit>()
        val fake = FakePairingHost(holdAtPinWait = gate)
        val e = env(fake)
        e.flow.start()
        runCurrent()
        fake.enteredPinWait.await()
        e.flow.cancel()
        gate.complete(Unit)
        withContext(Dispatchers.Default) { delay(300) }
        assertEquals(PairingState.Idle, e.flow.state.value)
        assertNull(store.pairing.first())
        assertTrue(e.saved.isEmpty())
        assertTrue(fake.calls.none { it.step == "clientchallenge" })
    }

    @Test
    fun forgetClears() = runTest {
        store.savePairing(oldPairing)
        val e = env(FakePairingHost())
        e.flow.forget().join()
        assertNull(store.pairing.first())
        assertEquals(listOf("forgetApps(pairingPresent=true)"), e.host.events)
    }

    @Test
    fun forgetLeavesTheLearnedUniqueIdInTheConfig() = runTest {
        store.savePairing(oldPairing)
        val learned = configured.copy(uniqueId = FakePairingHost.UNIQUE_ID, mac = "00:11:22:33:44:55")
        val e = env(FakePairingHost(), initial = learned)
        e.flow.forget().join()
        assertEquals(learned, e.host.config.value)
        assertTrue(e.saved.isEmpty())
    }

    @Test
    fun newAddressClearsActivePairing() = runTest {
        store.savePairing(oldPairing)
        val old = configured.copy(name = "testhost", uniqueId = FakePairingHost.UNIQUE_ID, mac = "00:11:22:33:44:55")
        val e = env(FakePairingHost(), initial = old)
        e.flow.setAddress(" 192.168.1.30 ")
        assertNull(store.pairing.first())
        assertEquals(GameHostConfig("192.168.1.30"), e.host.config.value)
        assertEquals(listOf("updateHost(pairingSaved=false)"), e.host.events)
    }

    @Test
    fun movingBetweenPcsKeepsTheirCertificatesSeparateAndForgetRemovesOnlyOne() = runTest {
        val first = configured.copy(uniqueId = oldPairing.hostUniqueId)
        val second = GameHostConfig("gaming.local", uniqueId = "second")
        val secondPairing = Pairing("second", "another-pem")
        val e = env(FakePairingHost(), initial = first)
        store.savePairing(oldPairing)
        e.flow.setAddress(second.address)
        e.host.config.value = second
        store.savePairing(secondPairing)
        e.flow.setAddress(first.address)
        assertEquals(oldPairing, store.pairing.first())
        e.flow.forget().join()
        e.flow.setAddress(second.address)
        assertEquals(secondPairing, store.pairing.first())
        e.flow.setAddress(first.address)
        assertNull(store.pairing.first())
    }

    @Test
    fun sameAddressKeepsPairing() = runTest {
        store.savePairing(oldPairing)
        val old = configured.copy(name = "testhost", mac = "00:11:22:33:44:55")
        val e = env(FakePairingHost(), initial = old)
        e.flow.setAddress("192.168.1.20")
        assertEquals(oldPairing, store.pairing.first())
        assertEquals(old, e.host.config.value)
        assertTrue(e.host.events.isEmpty())
    }

    @Test
    fun blankAddressClearsTheHost() = runTest {
        store.savePairing(oldPairing)
        val e = env(FakePairingHost())
        e.flow.setAddress("  ")
        assertNull(e.host.config.value)
        assertNull(store.pairing.first())
    }

    @Test
    fun configWriteFailureAfterSavingStillShowsPaired() = runTest {
        val host = RecordingHost(configured)
        val flow = PairingFlow(
            pairing = GameStreamPairing(FakePairingHost(), { identity }),
            store = store,
            host = host,
            updateHost = { throw IllegalStateException("disk") },
            scope = this,
            newPin = { "1234" },
            clock = { 0L },
        )
        flow.start()
        assertEquals(PairingState.Paired("testhost"), flow.state.first { it is PairingState.Paired || it is PairingState.Failed })
        assertEquals(FakePairingHost.UNIQUE_ID, store.pairing.first()?.hostUniqueId)
    }

    private companion object {
        val identity: ClientIdentity by lazy { newClientIdentity(System.currentTimeMillis()) }
    }
}
