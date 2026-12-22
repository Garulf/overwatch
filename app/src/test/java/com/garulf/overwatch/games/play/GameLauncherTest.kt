package com.garulf.overwatch.games.play

import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.StreamTarget
import com.garulf.overwatch.gamestream.GameHost
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.gamestream.ServerInfo
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.shelf.LaunchRecorder
import com.garulf.overwatch.stream.StreamClient
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private val portalApp = HostApp("7", "Portal 2", false)
private val bigPictureApp = HostApp("1", "Steam Big Picture", false)
private val info = ServerInfo("testhost", "11111111-2222-3333-4444-555555555555", "7.1", 47984, null, true, null)

private class FakeHost(
    initial: HostState,
    canWakeNow: Boolean = true,
    private val wakes: Boolean = true,
    private val wakesTo: HostState = HostState.Awake(info, paired = true),
    private val checksTo: HostState? = null,
) : GameHost {
    val hostState = MutableStateFlow(initial)
    var wakeCalls = 0
    var checks = 0
    override val config: StateFlow<GameHostConfig?> = MutableStateFlow(null)
    override val state: StateFlow<HostState> get() = hostState
    override val apps: Flow<List<HostApp>?> = emptyFlow()
    override val canWake: StateFlow<Boolean> = MutableStateFlow(canWakeNow)
    override suspend fun check(): HostState {
        checks++
        checksTo?.let { hostState.value = it }
        return hostState.value
    }
    override suspend fun refreshApps(maxAgeMs: Long) = Unit
    override suspend fun wakeAndWait(timeoutMs: Long, pollMs: Long): Boolean {
        wakeCalls++
        if (wakes) hostState.value = wakesTo
        return wakes
    }
    override suspend fun wakeOnly(): Boolean = true.also { wakeCalls++ }
    override fun startPolling(owner: Any) = Unit
    override fun stopPolling(owner: Any) = Unit
    override suspend fun forgetApps() = Unit
    override suspend fun appArt(hostId: String, appId: String): ByteArray? = null
    override suspend fun stopGame() = false
}

private class RecordingStarter(private val result: Boolean = true) : GameIntentStarter {
    val started = mutableListOf<LaunchIntent>()
    override fun start(intent: LaunchIntent): Boolean {
        started += intent
        return result
    }
}

private class Recorded(val profile: String, val key: String, val at: Long)

class GameLauncherTest {
    private val recorded = mutableListOf<Recorded>()
    private val recorder = LaunchRecorder { profile, key, at -> recorded += Recorded(profile, key, at) }
    private val now = Instant.ofEpochMilli(1_700_000_000_000)

    private val library = mutableMapOf<String, GameEntry>()

    private fun launcher(host: GameHost, starter: GameIntentStarter) =
        GameLauncher(host, starter, recorder, findGame = { key, _ -> library[key] }) { now }

    private fun awake(paired: Boolean = true) = HostState.Awake(info, paired)

    private val perGame = GameEntry("steam:620", "Portal 2", null, portalApp, StreamTarget.PerGame(portalApp))
        .also { library[it.key] = it }
    private val bigPicture = GameEntry("steam:440", "Team Fortress 2", null, null, StreamTarget.BigPicture(bigPictureApp))

    @Test
    fun awakeHostStartsTrampolineWithExtras() = runTest {
        val starter = RecordingStarter()
        val result = launcher(FakeHost(awake()), starter).launch(perGame, GameOption.MOONLIGHT, OWNER_PROFILE)
        assertEquals(GameLaunch.Started, result)
        assertEquals(
            listOf<LaunchIntent>(LaunchIntent.MoonlightApp(info.uniqueId, "testhost", "7", "Portal 2")),
            starter.started,
        )
    }

    @Test
    fun asleepWakesThenStarts() = runTest {
        val host = FakeHost(HostState.Asleep)
        val starter = RecordingStarter()
        assertEquals(GameLaunch.Started, launcher(host, starter).launch(perGame, GameOption.MOONLIGHT, OWNER_PROFILE))
        assertEquals(1, host.wakeCalls)
        assertEquals(1, starter.started.size)
    }

    @Test
    fun wakeLaunchesTheAppTheRefreshedListNames() = runTest {
        val renumbered = HostApp("12", "Portal 2", false)
        library[perGame.key] = perGame.copy(hostApp = renumbered, target = StreamTarget.PerGame(renumbered))
        val starter = RecordingStarter()
        assertEquals(GameLaunch.Started, launcher(FakeHost(HostState.Asleep), starter).launch(perGame, GameOption.MOONLIGHT, OWNER_PROFILE))
        assertEquals(
            listOf<LaunchIntent>(LaunchIntent.MoonlightApp(info.uniqueId, "testhost", "12", "Portal 2")),
            starter.started,
        )
    }

    @Test
    fun wakeWhereTheGameLeftTheHostIsNoTarget() = runTest {
        library[perGame.key] = perGame.copy(hostApp = null, target = StreamTarget.None)
        val starter = RecordingStarter()
        assertEquals(GameLaunch.NoTarget, launcher(FakeHost(HostState.Asleep), starter).launch(perGame, GameOption.MOONLIGHT, OWNER_PROFILE))
        assertTrue(starter.started.isEmpty())
        assertTrue(recorded.isEmpty())
    }

    @Test
    fun wakeWhereTheGameIsGoneIsNoTarget() = runTest {
        library.clear()
        val starter = RecordingStarter()
        assertEquals(GameLaunch.NoTarget, launcher(FakeHost(HostState.Asleep), starter).launch(perGame, GameOption.MOONLIGHT, OWNER_PROFILE))
        assertTrue(starter.started.isEmpty())
    }

    @Test
    fun checkingHostIsAskedBeforeWaking() = runTest {
        val host = FakeHost(HostState.Checking, checksTo = awake())
        val starter = RecordingStarter()
        assertEquals(GameLaunch.Started, launcher(host, starter).launch(perGame, GameOption.MOONLIGHT, OWNER_PROFILE))
        assertEquals(1, host.checks)
        assertEquals(0, host.wakeCalls)
    }

    @Test
    fun checkingHostThatIsAsleepGetsWoken() = runTest {
        val host = FakeHost(HostState.Checking, checksTo = HostState.Asleep)
        val starter = RecordingStarter()
        assertEquals(GameLaunch.Started, launcher(host, starter).launch(perGame, GameOption.MOONLIGHT, OWNER_PROFILE))
        assertEquals(1, host.wakeCalls)
    }

    @Test
    fun wakeTimeoutReports() = runTest {
        val starter = RecordingStarter()
        val result = launcher(FakeHost(HostState.Asleep, wakes = false), starter).launch(perGame, GameOption.MOONLIGHT, OWNER_PROFILE)
        assertEquals(GameLaunch.WakeFailed, result)
        assertTrue(starter.started.isEmpty())
        assertTrue(recorded.isEmpty())
    }

    @Test
    fun wakeToUnpairedHostNeverLaunches() = runTest {
        val host = FakeHost(HostState.Asleep, wakesTo = awake(paired = false))
        val starter = RecordingStarter()
        assertEquals(GameLaunch.NoTarget, launcher(host, starter).launch(perGame, GameOption.MOONLIGHT, OWNER_PROFILE))
        assertEquals(1, host.wakeCalls)
        assertTrue(starter.started.isEmpty())
        assertTrue(recorded.isEmpty())
    }

    @Test
    fun noMacReports() = runTest {
        val host = FakeHost(HostState.Asleep, canWakeNow = false)
        val starter = RecordingStarter()
        assertEquals(GameLaunch.NoWakeAddress, launcher(host, starter).launch(perGame, GameOption.MOONLIGHT, OWNER_PROFILE))
        assertEquals(0, host.wakeCalls)
        assertTrue(starter.started.isEmpty())
    }

    @Test
    fun unpairedAwakeHostNeverLaunches() = runTest {
        val starter = RecordingStarter()
        val result = launcher(FakeHost(awake(paired = false)), starter).launch(perGame, GameOption.MOONLIGHT, OWNER_PROFILE)
        assertEquals(GameLaunch.NoTarget, result)
        assertTrue(starter.started.isEmpty())
        assertTrue(recorded.isEmpty())
    }

    @Test
    fun noTargetNeverLaunches() = runTest {
        val entry = GameEntry("steam:1", "X", null, null, StreamTarget.None)
        val starter = RecordingStarter()
        assertEquals(GameLaunch.NoTarget, launcher(FakeHost(awake()), starter).launch(entry, GameOption.MOONLIGHT, OWNER_PROFILE))
        assertTrue(starter.started.isEmpty())
    }

    @Test
    fun bigPictureTargetLaunchesBigPictureApp() = runTest {
        val starter = RecordingStarter()
        launcher(FakeHost(awake()), starter).launch(bigPicture, GameOption.MOONLIGHT, OWNER_PROFILE)
        assertEquals(
            listOf<LaunchIntent>(LaunchIntent.MoonlightApp(info.uniqueId, "testhost", "1", "Steam Big Picture")),
            starter.started,
        )
    }

    @Test
    fun recordsGameKeyOnlyOnStart() = runTest {
        launcher(FakeHost(awake()), RecordingStarter()).launch(perGame, GameOption.MOONLIGHT, OWNER_PROFILE)
        assertEquals(listOf("steam:620"), recorded.map { it.key })
        assertEquals(OWNER_PROFILE.value, recorded.single().profile)
        assertEquals(now.toEpochMilli(), recorded.single().at)
    }

    @Test
    fun moonlightMissing() = runTest {
        val result = launcher(FakeHost(awake()), RecordingStarter(result = false)).launch(perGame, GameOption.MOONLIGHT, OWNER_PROFILE)
        assertEquals(GameLaunch.MoonlightMissing, result)
        assertTrue(recorded.isEmpty())
    }

    @Test
    fun steamLinkOpensApp() = runTest {
        val starter = RecordingStarter()
        val result = launcher(FakeHost(HostState.Asleep), starter).launch(perGame, GameOption.STEAM_LINK, OWNER_PROFILE)
        assertEquals(GameLaunch.Started, result)
        assertEquals(listOf<LaunchIntent>(LaunchIntent.SteamLink), starter.started)
        assertEquals(listOf("steam:620"), recorded.map { it.key })
    }

    @Test
    fun steamLinkMissing() = runTest {
        val result = launcher(FakeHost(awake()), RecordingStarter(result = false)).launch(perGame, GameOption.STEAM_LINK, OWNER_PROFILE)
        assertEquals(GameLaunch.SteamLinkMissing, result)
        assertTrue(recorded.isEmpty())
    }

    @Test
    fun openMoonlightStartsHome() {
        val starter = RecordingStarter()
        assertTrue(launcher(FakeHost(awake()), starter).openMoonlight())
        assertEquals(listOf<LaunchIntent>(LaunchIntent.MoonlightHome), starter.started)
    }

    @Test
    fun starterThrowingIsNotStarted() = runTest {
        val boom = GameIntentStarter { error("boom") }
        assertEquals(GameLaunch.MoonlightMissing, launcher(FakeHost(awake()), boom).launch(perGame, GameOption.MOONLIGHT, OWNER_PROFILE))
        assertFalse(launcher(FakeHost(awake()), boom).openMoonlight())
    }

    @Test
    fun recorderFailureStillStarted() = runTest {
        val failing = LaunchRecorder { _, _, _ -> error("db") }
        val launcher = GameLauncher(FakeHost(awake()), RecordingStarter(), failing, findGame = { _, _ -> null }) { now }
        assertEquals(GameLaunch.Started, launcher.launch(perGame, GameOption.MOONLIGHT, OWNER_PROFILE))
    }

    @Test
    fun consumeStartedIsOneShot() = runTest {
        val launcher = launcher(FakeHost(awake()), RecordingStarter())
        assertFalse(launcher.consumeStarted())
        launcher.launch(perGame, GameOption.MOONLIGHT, OWNER_PROFILE)
        assertTrue(launcher.consumeStarted())
        assertFalse(launcher.consumeStarted())
    }

    @Test
    fun onWakingRunsOnlyWhenThePcHasToWake() = runTest {
        var wakes = 0
        suspend fun play(host: FakeHost) =
            launcher(host, RecordingStarter()).launch(perGame, GameOption.MOONLIGHT, OWNER_PROFILE, onWaking = { wakes++ })
        play(FakeHost(awake()))
        assertEquals(0, wakes)
        play(FakeHost(HostState.Checking, checksTo = HostState.Asleep))
        assertEquals(1, wakes)
    }

    @Test
    fun overwatchStreamCarriesTheGameAndProfileForItsArt() = runTest {
        val starter = RecordingStarter()
        launcher(FakeHost(awake()), starter).launch(perGame, GameOption.MOONLIGHT, OWNER_PROFILE, StreamClient.OVERWATCH)
        assertEquals(listOf<LaunchIntent>(LaunchIntent.OverwatchStream("7", "Portal 2", "steam:620", OWNER_PROFILE)), starter.started)
    }

    @Test
    fun wakeOnlyDelegates() = runTest {
        val host = FakeHost(HostState.Asleep)
        assertTrue(launcher(host, RecordingStarter()).wakeOnly())
        assertEquals(1, host.wakeCalls)
    }
}
