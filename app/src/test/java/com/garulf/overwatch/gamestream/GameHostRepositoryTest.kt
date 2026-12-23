package com.garulf.overwatch.gamestream

import com.garulf.overwatch.data.HOST_APPS_KEY
import com.garulf.overwatch.data.HostAppEntity
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.security.cert.CertificateException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GameHostRepositoryTest {
    private val hostId = "11111111-2222-3333-4444-555555555555"
    private val mac = "00:11:22:33:44:55"
    private val base = GameHostConfig(address = "192.168.1.20")
    private val pairing = Pairing(hostId, "pem")
    private val players = MutableStateFlow(0)
    private val tmp = kotlin.io.path.createTempDirectory("hostart").toFile()
    private val artDir = File(tmp, "host_art")

    @After
    fun cleanUp() {
        tmp.deleteRecursively()
    }

    private fun info(
        uniqueId: String = hostId,
        mac: String? = this.mac,
        currentGame: String? = null,
    ) = ServerInfo("testhost", uniqueId, "7.1.431.-1", 47984, mac, true, currentGame)

    private class FakeApi : GameStreamApi {
        var onInfo: (Pairing?) -> ServerInfo = { throw IOException("down") }
        var apps: List<HostApp> = emptyList()
        var appsFailure: IOException? = null
        var art: suspend (String) -> ByteArray = { "art-$it".toByteArray() }
        var infoGate: CompletableDeferred<Unit>? = null
        var infoDelayMs = 0L
        val infoPairings = mutableListOf<Pairing?>()
        var appListCalls = 0
        val assetCalls = mutableListOf<String>()
        val cancels = mutableListOf<Pairing>()
        var cancelResult = true
        val calls get() = infoPairings.size + appListCalls + assetCalls.size

        override suspend fun serverInfo(host: GameHostConfig, pairing: Pairing?): ServerInfo {
            infoPairings += pairing
            infoGate?.await()
            if (infoDelayMs > 0) delay(infoDelayMs)
            return onInfo(pairing)
        }

        override suspend fun appList(host: GameHostConfig, pairing: Pairing): List<HostApp> {
            appListCalls++
            appsFailure?.let { throw it }
            return apps
        }

        override suspend fun appAsset(host: GameHostConfig, pairing: Pairing, appId: String): ByteArray {
            assetCalls += appId
            return art(appId)
        }

        override suspend fun pair(
            host: GameHostConfig,
            params: List<Pair<String, String>>,
            httpsWith: Pairing?,
            waitForPin: Boolean,
        ): PairResponse = error("the host status never pairs")

        override suspend fun cancel(host: GameHostConfig, pairing: Pairing): Boolean {
            cancels += pairing
            return cancelResult
        }
    }

    private class Sends : DatagramSender {
        var count = 0
        override fun send(bytes: ByteArray, target: InetSocketAddress) {
            count++
        }
    }

    private class Setup(
        val config: MutableStateFlow<GameHostConfig?>,
        val pairing: MutableStateFlow<Pairing?>,
        val api: FakeApi,
        val dao: InMemoryHostAppDao,
        val sends: Sends,
        val updates: MutableList<GameHostConfig?>,
        val repo: GameHostRepository,
    )

    private fun TestScope.setup(
        config: GameHostConfig? = base.copy(mac = mac),
        paired: Boolean = false,
        api: FakeApi = FakeApi(),
        onPollChange: (HostState, HostState) -> Unit = { _, _ -> },
    ): Setup {
        val configFlow = MutableStateFlow(config)
        val pairingFlow = MutableStateFlow(if (paired) pairing else null)
        val dao = InMemoryHostAppDao()
        val sends = Sends()
        val updates = mutableListOf<GameHostConfig?>()
        val io = StandardTestDispatcher(testScheduler)
        val repo = GameHostRepository(
            config = configFlow,
            pairing = pairingFlow,
            api = api,
            dao = dao,
            artDir = artDir,
            wol = WakeOnLan(sends, roundDelayMs = 0, io = io),
            updateHost = { transform ->
                configFlow.value = transform(configFlow.value)
                updates += configFlow.value
            },
            clock = { testScheduler.currentTime },
            scope = backgroundScope,
            io = io,
            openPlayerCount = players,
            onPollChange = onPollChange,
        )
        runCurrent()
        return Setup(configFlow, pairingFlow, api, dao, sends, updates, repo)
    }

    private fun Setup.awake(paired: Boolean = false) {
        api.onInfo = { info() }
        if (paired) pairing.value = this@GameHostRepositoryTest.pairing
    }

    @Test
    fun notSetUpWithoutAddress() = runTest {
        val s = setup(config = null)
        assertEquals(HostState.NotSetUp, s.repo.check())
        assertEquals(HostState.NotSetUp, s.repo.state.value)
        assertEquals(0, s.api.calls)
    }

    @Test
    fun asleepWhenServerInfoFails() = runTest {
        val s = setup()
        assertEquals(HostState.Asleep, s.repo.check())
        assertEquals(HostState.Asleep, s.repo.state.value)
    }

    @Test
    fun awakeLearnsMacAndUniqueId() = runTest {
        val s = setup(config = base)
        s.api.onInfo = { info() }
        val state = s.repo.check() as HostState.Awake
        assertFalse(state.paired)
        assertEquals(listOf<GameHostConfig?>(base.copy(name = "testhost", uniqueId = hostId, mac = mac)), s.updates)
        s.repo.check()
        assertEquals(1, s.updates.size)
    }

    @Test
    fun awakeWithoutMacKeepsKnownMac() = runTest {
        val s = setup()
        s.api.onInfo = { info(mac = null) }
        s.repo.check()
        assertEquals(mac, s.config.value?.mac)
    }

    @Test
    fun addressChangeDuringCheckKeepsNewAddress() = runTest {
        val s = setup(config = base)
        s.api.onInfo = { info() }
        s.api.infoGate = CompletableDeferred()
        val result = async { s.repo.check() }
        runCurrent()
        val moved = GameHostConfig(address = "10.0.0.80")
        s.config.value = moved
        runCurrent()
        s.api.infoGate!!.complete(Unit)
        result.await()
        assertEquals(moved, s.config.value)
        assertFalse(s.repo.state.value is HostState.Awake)
    }

    @Test
    fun checkingOnlyBeforeFirstAnswer() = runTest {
        val s = setup()
        s.api.onInfo = { info() }
        s.api.infoGate = CompletableDeferred()
        val first = async { s.repo.check() }
        runCurrent()
        assertEquals(HostState.Checking, s.repo.state.value)
        s.api.infoGate!!.complete(Unit)
        first.await()
        assertTrue(s.repo.state.value is HostState.Awake)

        s.api.infoGate = CompletableDeferred()
        val second = async { s.repo.check() }
        runCurrent()
        assertTrue(s.repo.state.value is HostState.Awake)
        s.api.infoGate!!.complete(Unit)
        second.await()
    }

    @Test
    fun stopGameCancelsOnThePairedHostThenRechecks() = runTest {
        val s = setup(paired = true)
        s.api.onInfo = { info(currentGame = if (s.api.cancels.isEmpty()) "7" else null) }
        assertEquals("7", (s.repo.check() as HostState.Awake).info.currentGame)
        assertTrue(s.repo.stopGame())
        assertEquals(listOf(pairing), s.api.cancels)
        assertEquals(null, (s.repo.state.value as HostState.Awake).info.currentGame)
    }

    @Test
    fun stopGameRefusedByTheHostIsFalse() = runTest {
        val s = setup(paired = true)
        s.awake(paired = true)
        s.api.cancelResult = false
        assertFalse(s.repo.stopGame())
    }

    @Test
    fun stopGameNeedsAPairing() = runTest {
        val s = setup()
        s.awake()
        assertFalse(s.repo.stopGame())
        assertTrue(s.api.cancels.isEmpty())
    }

    @Test
    fun pairedChecksUseHttps() = runTest {
        val s = setup(paired = true)
        s.awake(paired = true)
        val state = s.repo.check() as HostState.Awake
        assertTrue(state.paired)
        assertEquals(listOf<Pairing?>(pairing), s.api.infoPairings)
    }

    @Test
    fun tlsFailureFallsBackToHttpUnpaired() = runTest {
        val s = setup(paired = true)
        s.api.onInfo = { if (it != null) throw SSLHandshakeException("bad cert").apply { initCause(CertificateException("pin")) } else info() }
        val state = s.repo.check() as HostState.Awake
        assertFalse(state.paired)
        assertEquals(listOf<Pairing?>(pairing, null), s.api.infoPairings)
    }

    @Test
    fun serverInfo401FallsBackToHttpUnpaired() = runTest {
        val s = setup(paired = true)
        s.api.onInfo = { if (it != null) throw GameStreamStatusException(401) else info() }
        val state = s.repo.check() as HostState.Awake
        assertFalse(state.paired)
        assertEquals(listOf<Pairing?>(pairing, null), s.api.infoPairings)
        runCurrent()
        assertEquals(0, s.api.appListCalls)
    }

    @Test
    fun transientSslErrorIsNotUnpaired() = runTest {
        val s = setup(paired = true)
        s.api.onInfo = { throw SSLException("Connection reset") }
        assertEquals(HostState.Asleep, s.repo.check())
        assertEquals(listOf<Pairing?>(pairing), s.api.infoPairings)
    }

    @Test
    fun otherStatusErrorsAreNotUnpaired() = runTest {
        val s = setup(paired = true)
        s.api.onInfo = { throw GameStreamStatusException(500) }
        assertEquals(HostState.Asleep, s.repo.check())
        assertEquals(listOf<Pairing?>(pairing), s.api.infoPairings)
    }

    @Test
    fun httpFallbackLearnsOnlyNameAndMac() = runTest {
        val s = setup(config = base, paired = true)
        s.api.onInfo = { if (it != null) throw GameStreamStatusException(401) else info(uniqueId = "other-host").copy(httpsPort = 1234) }
        s.repo.check()
        assertEquals(base.copy(name = "testhost", mac = mac), s.config.value)
    }

    @Test
    fun wakeTimeoutCountsProbeTimeToo() = runTest {
        val s = setup()
        s.api.infoDelayMs = 2_000
        assertFalse(s.repo.wakeAndWait())
        assertEquals(120_000L, testScheduler.currentTime)
        assertEquals(HostState.Asleep, s.repo.state.value)
    }

    @Test
    fun canWakeRejectsMalformedMac() = runTest {
        val s = setup(config = base.copy(mac = "not-a-mac"))
        assertFalse(s.repo.canWake.value)
    }

    @Test
    fun forgetAppsWaitsForRefreshInFlight() = runTest {
        val s = setup(paired = true)
        s.api.apps = listOf(HostApp("1", "Desktop", false))
        s.api.art = { delay(1_000); "art".toByteArray() }
        val refresh = launch { s.repo.refreshApps() }
        runCurrent()
        val forget = launch { s.repo.forgetApps() }
        advanceTimeBy(500)
        assertFalse(forget.isCompleted)
        refresh.join()
        forget.join()
        assertEquals(emptyList<HostAppEntity>(), s.dao.observe(hostId).first())
        assertFalse(File(artDir, hostId).exists())
    }

    @Test
    fun uniqueIdMismatchIsUnpaired() = runTest {
        val s = setup(paired = true)
        s.api.onInfo = { info(uniqueId = "ffffffff-2222-3333-4444-555555555555") }
        assertFalse((s.repo.check() as HostState.Awake).paired)
    }

    @Test
    fun awakeTransitionRefreshesApps() = runTest {
        val s = setup(paired = true)
        s.awake()
        s.api.apps = listOf(HostApp("1", "Desktop", false))
        s.repo.check()
        runCurrent()
        assertEquals(1, s.api.appListCalls)
        s.repo.check()
        runCurrent()
        assertEquals(1, s.api.appListCalls)
    }

    @Test
    fun unpairedAwakeDoesNotRefreshApps() = runTest {
        val s = setup()
        s.awake()
        s.repo.check()
        runCurrent()
        assertEquals(0, s.api.appListCalls)
    }

    @Test
    fun refreshAppsReplacesList() = runTest {
        val s = setup(paired = true)
        s.api.apps = listOf(HostApp("2", "Steam Big Picture", true), HostApp("1", "Desktop", false))
        s.repo.refreshApps()
        assertEquals(
            listOf(
                HostAppEntity(hostId, "2", "Steam Big Picture", true, 0),
                HostAppEntity(hostId, "1", "Desktop", false, 1),
            ),
            s.dao.observe(hostId).first(),
        )
        assertEquals(listOf("Steam Big Picture", "Desktop"), s.repo.apps.first()?.map { it.title })
        assertEquals(0L, s.dao.fetchedAt(hostId, HOST_APPS_KEY))
    }

    @Test
    fun freshCacheSkipsTheHost() = runTest {
        val s = setup(paired = true)
        s.api.apps = listOf(HostApp("1", "Desktop", false))
        s.repo.refreshApps()
        s.repo.refreshApps()
        assertEquals(1, s.api.appListCalls)
        s.repo.refreshApps(maxAgeMs = 0)
        assertEquals(2, s.api.appListCalls)
    }

    @Test
    fun refreshAppsKeepsCacheOnFailure() = runTest {
        val s = setup(paired = true)
        s.api.apps = listOf(HostApp("1", "Desktop", false))
        s.repo.refreshApps()
        s.api.appsFailure = IOException("down")
        s.repo.refreshApps(maxAgeMs = 0)
        assertEquals(listOf("Desktop"), s.repo.apps.first()?.map { it.title })
    }

    @Test
    fun appsNullWhenNeverPaired() = runTest {
        val s = setup()
        assertNull(s.repo.apps.first())
        s.repo.refreshApps(0)
        assertEquals(0, s.api.appListCalls)
    }

    @Test
    fun refreshAppsDownloadsArt() = runTest {
        val s = setup(paired = true)
        s.api.apps = listOf(HostApp("1", "Desktop", false), HostApp("2", "Steam", false))
        s.repo.refreshApps()
        assertEquals("art-1", File(artDir, "$hostId/1.png").readText())
        assertEquals("art-2", File(artDir, "$hostId/2.png").readText())
    }

    @Test
    fun playbackDefersOnlyTheRemainingCovers() = runTest {
        val s = setup(paired = true)
        s.api.apps = listOf(HostApp("1", "Desktop", false), HostApp("2", "Steam", false))
        s.api.art = { id ->
            if (id == "1") players.value = 1
            "art-$id".toByteArray()
        }
        s.repo.refreshApps()
        runCurrent()
        assertEquals(listOf("Desktop", "Steam"), s.repo.apps.first()?.map { it.title })
        assertEquals(listOf("1"), s.api.assetCalls)
        players.value = 0
        runCurrent()
        assertEquals(listOf("1", "2"), s.api.assetCalls)
        assertEquals("art-2", s.repo.appArt(hostId, "2")?.decodeToString())
    }

    @Test
    fun deferredCoversRespectNewListsAndForgottenHosts() = runTest {
        val s = setup(paired = true)
        players.value = 1
        s.api.apps = listOf(HostApp("1", "Desktop", false))
        s.repo.refreshApps(0)
        s.api.apps = listOf(HostApp("2", "Steam", false))
        s.repo.refreshApps(0)
        runCurrent()
        assertTrue(s.api.assetCalls.isEmpty())
        players.value = 0
        runCurrent()
        assertEquals(listOf("2"), s.api.assetCalls)
        players.value = 1
        s.api.apps = listOf(HostApp("3", "Doom", false))
        s.repo.refreshApps(0)
        s.repo.forgetApps()
        players.value = 0
        runCurrent()
        assertEquals(listOf("2"), s.api.assetCalls)
        assertFalse(File(artDir, hostId).exists())
    }

    @Test
    fun removedAppsLoseArt() = runTest {
        val s = setup(paired = true)
        s.api.apps = listOf(HostApp("1", "Desktop", false), HostApp("2", "Steam", false))
        s.repo.refreshApps()
        s.api.apps = listOf(HostApp("1", "Desktop", false))
        s.repo.refreshApps(0)
        assertTrue(File(artDir, "$hostId/1.png").exists())
        assertFalse(File(artDir, "$hostId/2.png").exists())
    }

    @Test
    fun failedArtDownloadKeepsOlderFile() = runTest {
        val s = setup(paired = true)
        s.api.apps = listOf(HostApp("1", "Desktop", false))
        s.repo.refreshApps()
        s.api.art = { throw IOException("no art") }
        s.repo.refreshApps(0)
        assertEquals("art-1", File(artDir, "$hostId/1.png").readText())
    }

    @Test
    fun unsafeAppIdsGetNoArtFile() = runTest {
        val s = setup(paired = true)
        s.api.apps = listOf(HostApp("../escape", "Evil", false))
        s.repo.refreshApps()
        assertEquals(emptyList<String>(), s.api.assetCalls)
        assertFalse(File(artDir, "escape.png").exists())
    }

    @Test
    fun appArtNeverCallsHost() = runTest {
        val s = setup(paired = true)
        s.api.apps = listOf(HostApp("1", "Desktop", false))
        s.repo.refreshApps()
        val before = s.api.calls
        assertEquals("art-1", s.repo.appArt(hostId, "1")?.decodeToString())
        assertNull(s.repo.appArt(hostId, "9"))
        assertNull(s.repo.appArt(hostId, "../1"))
        assertNull(s.repo.appArt("ffffffff-2222-3333-4444-555555555555", "1"))
        assertNull(s.repo.appArt("../$hostId", "1"))
        assertEquals(before, s.api.calls)
    }

    @Test
    fun forgetAppsClearsRowsAndArt() = runTest {
        val s = setup(paired = true)
        s.api.apps = listOf(HostApp("1", "Desktop", false))
        s.repo.refreshApps()
        s.repo.forgetApps()
        assertEquals(emptyList<HostAppEntity>(), s.dao.observe(hostId).first())
        assertNull(s.dao.fetchedAt(hostId, HOST_APPS_KEY))
        assertFalse(File(artDir, hostId).exists())
    }

    @Test
    fun wakeAndWaitPollsUntilAwake() = runTest {
        val s = setup()
        var answers = 0
        s.api.onInfo = { if (++answers < 3) throw IOException("asleep") else info() }
        assertTrue(s.repo.wakeAndWait())
        assertEquals(6_000L, testScheduler.currentTime)
        assertEquals(15, s.sends.count)
        assertTrue(s.repo.state.value is HostState.Awake)
    }

    @Test
    fun wakingShowsWhileWaiting() = runTest {
        val s = setup()
        val result = async { s.repo.wakeAndWait() }
        runCurrent()
        assertEquals(HostState.Waking, s.repo.state.value)
        advanceTimeBy(30_000)
        assertEquals(HostState.Waking, s.repo.state.value)
        result.cancel()
    }

    @Test
    fun wakeAndWaitTimesOut() = runTest {
        val s = setup()
        assertFalse(s.repo.wakeAndWait())
        assertEquals(120_000L, testScheduler.currentTime)
        assertEquals(HostState.Asleep, s.repo.state.value)
    }

    @Test
    fun cancellingWakeRestoresLastState() = runTest {
        val s = setup()
        s.repo.check()
        assertEquals(HostState.Asleep, s.repo.state.value)
        val result = async { s.repo.wakeAndWait() }
        runCurrent()
        assertEquals(HostState.Waking, s.repo.state.value)
        result.cancel()
        runCurrent()
        assertEquals(HostState.Asleep, s.repo.state.value)
    }

    @Test
    fun wakingSendsTheWakePacketsAgainUntilThePcAnswers() = runTest {
        val s = setup()
        val result = async { s.repo.wakeAndWait() }
        advanceTimeBy(15_000)
        assertEquals(15, s.sends.count)
        advanceTimeBy(1)
        assertEquals(30, s.sends.count)
        advanceTimeBy(15_000)
        assertEquals(45, s.sends.count)
        s.awake()
        assertTrue(result.await())
        advanceTimeBy(60_000)
        assertEquals(45, s.sends.count)
    }

    @Test
    fun wakeOnlySendsTheWakePacketsAgainUntilItGivesUp() = runTest {
        val s = setup()
        s.repo.wakeOnly()
        advanceTimeBy(15_001)
        assertEquals(30, s.sends.count)
        advanceTimeBy(120_000)
        val sent = s.sends.count
        advanceTimeBy(60_000)
        assertEquals(sent, s.sends.count)
    }

    @Test
    fun cancellingAWakeStopsSendingPackets() = runTest {
        val s = setup()
        val result = async { s.repo.wakeAndWait() }
        runCurrent()
        result.cancel()
        advanceTimeBy(60_000)
        assertEquals(15, s.sends.count)
    }

    @Test
    fun cancellingPlayAfterTheWakeWatchEndsShowsAsleep() = runTest {
        val s = setup()
        s.repo.wakeOnly()
        advanceTimeBy(60_000)
        val play = async { s.repo.wakeAndWait() }
        advanceTimeBy(70_000)
        play.cancel()
        runCurrent()
        assertEquals(HostState.Asleep, s.repo.state.value)
    }

    @Test
    fun cancellingPlayDuringTheWakeWatchKeepsWaking() = runTest {
        val s = setup()
        s.repo.wakeOnly()
        advanceTimeBy(60_000)
        val play = async { s.repo.wakeAndWait() }
        advanceTimeBy(30_000)
        play.cancel()
        runCurrent()
        assertEquals(HostState.Waking, s.repo.state.value)
        advanceTimeBy(30_001)
        assertEquals(HostState.Asleep, s.repo.state.value)
    }

    @Test
    fun noMacCannotWake() = runTest {
        val s = setup(config = base)
        assertFalse(s.repo.canWake.value)
        assertFalse(s.repo.wakeAndWait())
        assertFalse(s.repo.wakeOnly())
        assertEquals(0, s.sends.count)
        assertEquals(0, s.api.calls)
    }

    @Test
    fun canWakeNeedsAddressAndMac() = runTest {
        val s = setup()
        assertTrue(s.repo.canWake.value)
        s.config.value = base
        runCurrent()
        assertFalse(s.repo.canWake.value)
    }

    @Test
    fun gameNightChecksThePairedPcAndUsesOneExistingWakeWatch() = runTest {
        val pc = base.copy(mac = mac, uniqueId = hostId)
        val s = setup(config = pc, paired = true)
        assertEquals(pc, s.repo.pairedPc())
        assertEquals(0, s.api.calls)
        assertEquals(0, s.sends.count)
        assertEquals(PairedWake.SENT, s.repo.wakePaired(pc))
        assertEquals(HostState.Waking, s.repo.state.value)
        assertEquals(PairedWake.WAKING, s.repo.wakePaired(pc))
        assertEquals(15, s.sends.count)
    }

    @Test
    fun gameNightSkipsAwakeMissingAndChangedHosts() = runTest {
        val pc = base.copy(uniqueId = hostId)
        val s = setup(config = pc)
        assertNull(s.repo.pairedPc())
        assertEquals(PairedWake.NEEDS_PAIRING, s.repo.wakePaired(pc))
        s.pairing.value = pairing
        assertEquals(PairedWake.NO_MAC, s.repo.wakePaired(pc))
        s.config.value = pc.copy(mac = mac)
        assertEquals(PairedWake.NEEDS_PAIRING, s.repo.wakePaired(pc))
        s.awake(paired = true)
        assertEquals(PairedWake.AWAKE, s.repo.wakePaired(pc.copy(mac = mac)))
        assertEquals(0, s.sends.count)
    }

    @Test
    fun gameNightDoesNotWakeAfterUnpairingOrCancellingDuringTheProbe() = runTest {
        val pc = base.copy(mac = mac, uniqueId = hostId)
        val s = setup(config = pc, paired = true)
        val gate = CompletableDeferred<Unit>()
        s.api.infoGate = gate
        val cancelled = async { s.repo.wakePaired(pc) }
        runCurrent()
        cancelled.cancel()
        val changed = async { s.repo.wakePaired(pc) }
        runCurrent()
        s.pairing.value = null
        gate.complete(Unit)
        assertEquals(PairedWake.NEEDS_PAIRING, changed.await())
        assertTrue(cancelled.isCancelled)
        assertEquals(0, s.sends.count)
    }

    @Test
    fun wakeOnlyReturnsOnceSentAndShowsWaking() = runTest {
        val s = setup()
        s.repo.check()
        val callsBefore = s.api.calls
        assertTrue(s.repo.wakeOnly())
        assertEquals(15, s.sends.count)
        assertEquals(callsBefore, s.api.calls)
        assertEquals(HostState.Waking, s.repo.state.value)
    }

    @Test
    fun wakeOnlyWatchesUntilAwake() = runTest {
        val s = setup()
        var answers = 0
        s.api.onInfo = { if (++answers < 3) throw IOException("asleep") else info() }
        s.repo.wakeOnly()
        advanceTimeBy(3_001)
        assertEquals(HostState.Waking, s.repo.state.value)
        advanceTimeBy(3_000)
        assertTrue(s.repo.state.value is HostState.Awake)
    }

    @Test
    fun wakeOnlyTimesOutBackToAsleep() = runTest {
        val s = setup()
        s.repo.check()
        s.repo.wakeOnly()
        advanceTimeBy(119_000)
        assertEquals(HostState.Waking, s.repo.state.value)
        advanceTimeBy(1_001)
        assertEquals(HostState.Asleep, s.repo.state.value)
    }

    @Test
    fun wakeOnlyKeepsWakingWhenScreensStopPolling() = runTest {
        val s = setup()
        val screen = Any()
        s.repo.startPolling(screen)
        runCurrent()
        s.repo.wakeOnly()
        s.repo.stopPolling(screen)
        advanceTimeBy(30_000)
        assertEquals(HostState.Waking, s.repo.state.value)
    }

    @Test
    fun pollingOnlyWithOwners() = runTest {
        val s = setup()
        val a = Any()
        val b = Any()
        s.repo.startPolling(a)
        s.repo.startPolling(b)
        runCurrent()
        assertEquals(1, s.api.infoPairings.size)
        advanceTimeBy(10_001)
        assertEquals(2, s.api.infoPairings.size)
        s.repo.stopPolling(a)
        advanceTimeBy(10_000)
        assertEquals(3, s.api.infoPairings.size)
        s.repo.stopPolling(b)
        advanceTimeBy(60_000)
        assertEquals(3, s.api.infoPairings.size)
    }

    @Test
    fun firstPollSetsTheBaselineAndLaterChangesAreReported() = runTest {
        val changes = mutableListOf<Pair<HostState, HostState>>()
        val s = setup(onPollChange = { previous, current -> changes += previous to current })
        s.awake()
        val screen = Any()
        s.repo.startPolling(screen)
        runCurrent()
        assertEquals(emptyList<Pair<HostState, HostState>>(), changes)

        advanceTimeBy(10_001)
        assertEquals(emptyList<Pair<HostState, HostState>>(), changes)

        s.api.onInfo = { throw IOException("down") }
        advanceTimeBy(10_000)
        assertEquals(listOf(HostState.Awake(info(), paired = false) to HostState.Asleep), changes)
        s.repo.stopPolling(screen)
    }

    @Test
    fun restartedPollingNeverReportsAStaleChange() = runTest {
        val changes = mutableListOf<Pair<HostState, HostState>>()
        val s = setup(onPollChange = { previous, current -> changes += previous to current })
        s.awake()
        val screen = Any()
        s.repo.startPolling(screen)
        runCurrent()
        s.repo.stopPolling(screen)

        s.api.onInfo = { throw IOException("down") }
        advanceTimeBy(60_000)
        s.repo.startPolling(screen)
        runCurrent()
        advanceTimeBy(10_001)

        assertEquals(emptyList<Pair<HostState, HostState>>(), changes)
        s.repo.stopPolling(screen)
    }

    @Test
    fun lastPollerLeavingForgetsTheAnswer() = runTest {
        val s = setup()
        s.awake()
        val screen = Any()
        s.repo.startPolling(screen)
        runCurrent()
        assertTrue(s.repo.state.value is HostState.Awake)
        s.repo.stopPolling(screen)
        assertEquals(HostState.Checking, s.repo.state.value)
    }

    @Test
    fun notSetUpSurvivesTheLastPollerLeaving() = runTest {
        val s = setup(config = null)
        val screen = Any()
        s.repo.startPolling(screen)
        runCurrent()
        s.repo.stopPolling(screen)
        assertEquals(HostState.NotSetUp, s.repo.state.value)
    }

    @Test
    fun reopeningAScreenRefreshesAStaleAppList() = runTest {
        val s = setup(paired = true)
        s.awake()
        s.api.apps = listOf(HostApp("1", "Desktop", false))
        val screen = Any()
        s.repo.startPolling(screen)
        runCurrent()
        assertEquals(1, s.api.appListCalls)
        s.repo.stopPolling(screen)
        advanceTimeBy(HOST_APPS_MAX_AGE_MS / 2)
        s.repo.startPolling(screen)
        runCurrent()
        assertEquals(1, s.api.appListCalls)
        s.repo.stopPolling(screen)
        advanceTimeBy(HOST_APPS_MAX_AGE_MS)
        s.repo.startPolling(screen)
        runCurrent()
        assertEquals(2, s.api.appListCalls)
        s.repo.stopPolling(screen)
    }

    @Test
    fun wakeAndWaitReturnsOnceTheListIsSavedWithoutWaitingForArt() = runTest {
        val s = setup(paired = true)
        var answers = 0
        s.api.onInfo = { if (++answers < 2) throw IOException("asleep") else info() }
        s.api.apps = listOf(HostApp("1", "Desktop", false))
        s.api.art = { delay(10_000); "art".toByteArray() }
        assertTrue(s.repo.wakeAndWait())
        assertEquals(listOf("Desktop"), s.repo.apps.first()?.map { it.title })
        assertEquals(1, s.api.appListCalls)
        assertFalse(File(artDir, "$hostId/1.png").exists())
        advanceTimeBy(10_001)
        assertTrue(File(artDir, "$hostId/1.png").exists())
        assertEquals(1, s.api.appListCalls)
    }

    @Test
    fun refreshKeepsArtItAlreadyHasForUnchangedApps() = runTest {
        val s = setup(paired = true)
        s.api.apps = listOf(HostApp("1", "Desktop", false), HostApp("2", "Steam", false))
        s.repo.refreshApps()
        runCurrent()
        assertEquals(listOf("1", "2"), s.api.assetCalls)
        s.api.apps = listOf(HostApp("1", "Desktop", false), HostApp("2", "Steam Big Picture", false), HostApp("3", "Doom", false))
        s.repo.refreshApps(0)
        runCurrent()
        assertEquals(listOf("1", "2", "2", "3"), s.api.assetCalls)
    }

    @Test
    fun homeNeverPolls() = runTest {
        val s = setup(paired = true)
        s.api.apps = listOf(HostApp("1", "Desktop", false))
        val states = launch { s.repo.state.collect { } }
        val apps = launch { s.repo.apps.collect { } }
        s.repo.appArt(hostId, "1")
        advanceTimeBy(120_000)
        assertEquals(0, s.api.calls)
        states.cancel()
        apps.cancel()
    }
}
