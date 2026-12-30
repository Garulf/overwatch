package com.garulf.overwatch.games.ui

import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.ArtMatches
import com.garulf.overwatch.games.GameLibrary
import com.garulf.overwatch.games.NoArtMatches
import com.garulf.overwatch.games.play.GameAction
import com.garulf.overwatch.games.play.GameDefaultStore
import com.garulf.overwatch.games.play.GameIntentStarter
import com.garulf.overwatch.games.play.GameLauncher
import com.garulf.overwatch.games.play.GameOption
import com.garulf.overwatch.games.play.LaunchIntent
import com.garulf.overwatch.gamestream.GameHost
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.notify.NoticeTarget
import com.garulf.overwatch.notify.OwnEvent
import com.garulf.overwatch.gamestream.ServerInfo
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.steam.SteamAssets
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.steam.SteamLibrary
import com.garulf.overwatch.steam.SteamStatus
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GameViewModelTest {
    private val profile = ProfileId("owner")
    private val defaults = FakeDefaults()
    private val starter = RecordingStarter()
    private var moonlight = true
    private var steamLink = true
    private var recordGate: CompletableDeferred<Unit>? = null
    private val created = mutableListOf<GameViewModel>()
    private val posted = mutableListOf<OwnEvent>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        runBlocking { created.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(
        host: FakeHost = FakeHost(awake),
        steam: FakeSteam = FakeSteam(listOf(tf2)),
        key: String = "steam:440",
        matches: ArtMatches = NoArtMatches,
        launches: List<LaunchStat> = emptyList(),
    ): GameViewModel {
        val library = GameLibrary(steam, host, Dispatchers.Unconfined, matches)
        val launcher = GameLauncher(
            host,
            starter,
            recorder = { _, _, _ -> recordGate?.await() },
            findGame = { key, owner -> library.game(key, owner).first() },
            clock = { Instant.EPOCH },
        )
        val packages = com.garulf.overwatch.games.play.PackageCheck {
            when (it) {
                "com.limelight" -> moonlight
                "com.valvesoftware.steamlink" -> steamLink
                else -> false
            }
        }
        val viewModel = GameViewModel(
            key, profile, library, host, defaults, launcher, packages,
            compute = UnconfinedTestDispatcher(testScheduler), notices = { posted += it },
            launchStats = flowOf(launches),
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
        created += viewModel
        return viewModel
    }

    private suspend fun GameViewModel.await(condition: (GameUiState) -> Boolean): GameUiState = state.first(condition)

    @Test
    fun cachedEntryShown() = runTest {
        val viewModel = viewModel()
        val state = viewModel.await { it.entry != null }
        assertEquals("steam:440", state.entry?.key)
        assertEquals("Play", state.model?.ui?.label)
        assertEquals("testhost", state.hostName)
        assertEquals(info.uniqueId, state.hostId)
        assertNull(state.message)
    }

    @Test
    fun notFoundMessage() = runTest {
        val viewModel = viewModel(key = "steam:999")
        val state = viewModel.await { it.message != null }
        assertEquals("This game is no longer in your library.", state.message)
        assertNull(state.model)
    }

    @Test
    fun loadingShowsNoCopy() = runTest {
        val host = FakeHost(HostState.Checking, initialApps = null)
        val viewModel = viewModel(host, FakeSteam(null, SteamStatus.Loading))
        val state = viewModel.state.value
        assertNull(state.entry)
        assertNull(state.message)
    }

    @Test
    fun notSetUpGetsItsOwnCopy() = runTest {
        val host = FakeHost(HostState.NotSetUp, initialApps = null, hostConfig = null)
        val viewModel = viewModel(host, FakeSteam(null, SteamStatus.NotSetUp))
        val state = viewModel.await { it.message != null }
        assertEquals(GAME_NOT_SET_UP_MESSAGE, state.message)
    }

    @Test
    fun rejectedKeyShowsSteamNote() = runTest {
        val host = FakeHost(HostState.NotSetUp, initialApps = null, hostConfig = null)
        val viewModel = viewModel(host, FakeSteam(null, SteamStatus.KeyRejected))
        assertEquals(
            "Steam didn't accept the API key. Check it in Settings.",
            viewModel.await { it.message != null }.message,
        )
    }

    @Test
    fun playStartsLauncher() = runTest {
        val viewModel = viewModel()
        viewModel.await { it.model != null }
        viewModel.play()
        assertEquals(listOf<LaunchIntent>(LaunchIntent.MoonlightApp(info.uniqueId, "testhost", "7", "Team Fortress 2")), starter.started)
    }

    @Test
    fun directPlayUsesTheSavedLaunchOption() = runTest {
        defaults.set(profile.value, "steam:440", GameOption.STEAM_LINK)
        assertNull(viewModel().playWhenReady())
        assertEquals(listOf<LaunchIntent>(LaunchIntent.SteamLink), starter.started)
    }

    @Test
    fun directPlayReportsAGameThatLeftTheLibrary() = runTest {
        assertEquals(GAME_GONE_MESSAGE, viewModel(key = "steam:999").playWhenReady())
        assertTrue(starter.started.isEmpty())
    }

    @Test
    fun directPlayExplainsWhyTheGameCannotStream() = runTest {
        moonlight = false
        steamLink = false
        assertEquals("Install Moonlight on this TV to stream it.", viewModel().playWhenReady())
        assertTrue(starter.started.isEmpty())
    }

    @Test
    fun pickPersistsDefault() = runTest {
        val viewModel = viewModel()
        viewModel.await { it.model != null }
        viewModel.pick(GameOption.STEAM_LINK)
        assertEquals(GameOption.STEAM_LINK, defaults.stored.value["steam:440"])
        assertEquals(listOf<LaunchIntent>(LaunchIntent.SteamLink), starter.started)
        assertEquals("Stream", viewModel.await { it.model?.ui?.label == "Stream" }.model?.ui?.label)
    }

    @Test
    fun wakeKeepsTheButtonLabelThenStarts() = runTest {
        val host = FakeHost(HostState.Asleep).apply { wakeGate = CompletableDeferred() }
        val viewModel = viewModel(host)
        assertEquals("Wake & Play", viewModel.await { it.model != null }.model?.ui?.label)
        viewModel.play()
        val waking = viewModel.await { it.waking }
        assertEquals("Wake & Play", waking.model?.ui?.label)
        assertTrue(starter.started.isEmpty())
        host.wakeGate?.complete(Unit)
        viewModel.await { !it.waking }
        assertEquals(1, starter.started.size)
        assertEquals(1, host.wakeCalls)
    }

    @Test
    fun aHostFoundAsleepAtLaunchStillCountsAsWaking() = runTest {
        val host = FakeHost(HostState.Checking).apply {
            checksTo = HostState.Asleep
            wakeGate = CompletableDeferred()
        }
        val viewModel = viewModel(host)
        viewModel.await { it.model != null }
        viewModel.play()
        viewModel.await { it.waking }
        host.wakeGate?.complete(Unit)
        viewModel.await { !it.waking }
        assertEquals(1, starter.started.size)
    }

    @Test
    fun backCancelsWake() = runTest {
        val host = FakeHost(HostState.Asleep).apply { wakeGate = CompletableDeferred() }
        val viewModel = viewModel(host)
        viewModel.await { it.model != null }
        viewModel.play()
        viewModel.await { it.waking }
        host.hostState.value = HostState.Asleep
        viewModel.cancelWake()
        host.wakeGate?.complete(Unit)
        val state = viewModel.await { !it.waking }
        assertEquals("Wake & Play", state.model?.ui?.label)
        assertTrue(starter.started.isEmpty())
    }

    @Test
    fun pickWhileWakingSavesAtMostAndDoesNotLaunch() = runTest {
        val host = FakeHost(HostState.Asleep).apply { wakeGate = CompletableDeferred() }
        val viewModel = viewModel(host)
        viewModel.await { it.model != null }
        viewModel.play()
        viewModel.await { it.waking }
        viewModel.pick(GameOption.STEAM_LINK)
        assertTrue(starter.started.none { it == LaunchIntent.SteamLink })
        assertEquals(1, host.wakeCalls)
        host.wakeGate?.complete(Unit)
        viewModel.await { !it.waking }
        assertEquals(1, starter.started.size)
        assertTrue(starter.started.single() is LaunchIntent.MoonlightApp)
    }

    @Test
    fun playWhileHostIsWakingOnItsOwnWaitsForIt() = runTest {
        val host = FakeHost(HostState.Waking).apply { wakeGate = CompletableDeferred() }
        val viewModel = viewModel(host)
        assertEquals("Wake & Play", viewModel.await { it.model != null }.model?.ui?.label)
        viewModel.play()
        viewModel.await { it.waking }
        assertTrue(starter.started.isEmpty())
        host.wakeGate?.complete(Unit)
        viewModel.await { !it.waking }
        assertEquals(1, starter.started.size)
    }

    @Test
    fun moonlightMissingMessage() = runTest {
        starter.accepts = false
        val viewModel = viewModel()
        viewModel.await { it.model != null }
        viewModel.play()
        assertEquals("Moonlight isn't installed on this TV.", viewModel.await { it.message != null }.message)
    }

    @Test
    fun wakeFailureMessage() = runTest {
        val host = FakeHost(HostState.Asleep, canWakeNow = false)
        val viewModel = viewModel(host)
        viewModel.await { it.model != null }
        viewModel.play()
        assertEquals(
            "Can't wake testhost yet. Pair it once while it's awake.",
            viewModel.await { it.message != null }.message,
        )
    }

    @Test
    fun unexpectedLaunchFailureBecomesAMessage() = runTest {
        val host = FakeHost(HostState.Asleep).apply { wakeFailure = IllegalStateException("boom") }
        val viewModel = viewModel(host)
        viewModel.await { it.model != null }
        viewModel.play()
        val state = viewModel.await { it.message != null }
        assertEquals(LAUNCH_FAILED_MESSAGE, state.message)
        assertFalse(state.waking)
    }

    @Test
    fun wakeFailurePostsCouldntWake() = runTest {
        val host = FakeHost(HostState.Asleep).apply { wakeOnlyResult = false }
        val viewModel = viewModel(host)
        viewModel.await { it.model != null }
        viewModel.runAction(GameAction.WAKE_PC)
        viewModel.await { it.message != null }
        assertEquals(
            listOf(
                OwnEvent(
                NoticeFamily.GAME_HOST,
                "wake:192.168.1.20",
                "Couldn't wake testhost",
                "Check its power and Wake-on-LAN.",
                NoticeTarget.Games,
            ),
            ),
            posted,
        )
    }

    @Test
    fun wakePcActionWakesOnly() = runTest {
        val host = FakeHost(HostState.Asleep)
        val viewModel = viewModel(host)
        viewModel.await { it.model != null }
        viewModel.runAction(GameAction.WAKE_PC)
        assertEquals(1, host.wakeOnlyCalls)
        viewModel.await { it.waking }
        host.hostState.value = awake
        val after = viewModel.await { !it.waking && it.model?.ui?.label == "Play" }
        assertNull(after.message)
        assertTrue(starter.started.isEmpty())
    }

    @Test
    fun wakePcThatNeverComesOnlineSaysSo() = runTest {
        val host = FakeHost(HostState.Asleep)
        val viewModel = viewModel(host)
        viewModel.await { it.model != null }
        viewModel.runAction(GameAction.WAKE_PC)
        viewModel.await { it.waking }
        host.hostState.value = HostState.Asleep
        val state = viewModel.await { it.message != null && !it.waking }
        assertEquals(wakeFailedMessage("testhost"), state.message)
    }

    @Test
    fun cancellingWakePcStopsWaitingWithoutAMessage() = runTest {
        val host = FakeHost(HostState.Asleep)
        val viewModel = viewModel(host)
        viewModel.await { it.model != null }
        viewModel.runAction(GameAction.WAKE_PC)
        viewModel.await { it.waking }
        viewModel.cancelWake()
        host.hostState.value = HostState.Asleep
        assertNull(viewModel.await { !it.waking }.message)
        assertTrue(posted.isEmpty())
    }

    @Test
    fun openMoonlightActionStartsMoonlightHome() = runTest {
        val viewModel = viewModel()
        viewModel.await { it.model != null }
        viewModel.runAction(GameAction.OPEN_MOONLIGHT)
        assertEquals(listOf<LaunchIntent>(LaunchIntent.MoonlightHome), starter.started)
    }

    @Test
    fun propertiesActionShowsPanel() = runTest {
        val viewModel = viewModel()
        viewModel.await { it.model != null }
        viewModel.runAction(GameAction.PROPERTIES)
        assertTrue(viewModel.await { it.showProperties }.showProperties)
        viewModel.closeProperties()
        assertFalse(viewModel.await { !it.showProperties }.showProperties)
    }

    @Test
    fun pollingFollowsResumeAndPause() = runTest {
        val host = FakeHost(awake)
        val viewModel = viewModel(host)
        viewModel.onResume()
        viewModel.onPause()
        assertEquals(listOf("start", "stop"), host.pollers)
    }

    @Test
    fun resumeRefreshesTheHostAppsWhenAwake() = runTest {
        val host = FakeHost(awake)
        viewModel(host).onResume()
        assertEquals(1, host.appRefreshes)
    }

    @Test
    fun resumeLeavesTheHostAloneWhenAsleep() = runTest {
        val host = FakeHost(HostState.Asleep)
        viewModel(host).onResume()
        assertEquals(0, host.appRefreshes)
    }

    @Test
    fun wakeLaunchesTheAppFromTheRefreshedList() = runTest {
        val host = FakeHost(HostState.Asleep, initialApps = listOf(tf2App)).apply { wakeGate = CompletableDeferred() }
        val viewModel = viewModel(host)
        viewModel.await { it.model != null }
        viewModel.play()
        viewModel.await { it.waking }
        host.appList.value = listOf(tf2App.copy(appId = "70"))
        host.wakeGate?.complete(Unit)
        viewModel.await { !it.waking }
        assertEquals("70", (starter.started.single() as LaunchIntent.MoonlightApp).appId)
    }

    @Test
    fun stopAsksFirstThenStopsTheRunningGame() = runTest {
        val host = FakeHost(tf2Running).apply { stopGate = CompletableDeferred() }
        val viewModel = viewModel(host)
        assertTrue(viewModel.await { it.model?.ui?.label == "Resume" }.model!!.ui.stoppable)
        viewModel.askStop()
        assertTrue(viewModel.await { it.confirmingStop }.confirmingStop)
        assertEquals(0, host.stopCalls)
        viewModel.confirmStop()
        val stopping = viewModel.await { it.model?.ui?.label == "Stopping..." }
        assertFalse(stopping.confirmingStop)
        assertEquals(1, host.stopCalls)
        host.stopGate?.complete(Unit)
        val done = viewModel.await { it.model?.ui?.label == "Play" }
        assertFalse(done.model!!.ui.stoppable)
        assertNull(done.message)
    }

    @Test
    fun dismissingTheExitQuestionLeavesTheGameRunning() = runTest {
        val host = FakeHost(tf2Running)
        val viewModel = viewModel(host)
        viewModel.await { it.model?.ui?.stoppable == true }
        viewModel.askStop()
        viewModel.await { it.confirmingStop }
        viewModel.dismissStop()
        assertFalse(viewModel.await { !it.confirmingStop }.confirmingStop)
        viewModel.confirmStop()
        assertEquals(0, host.stopCalls)
    }

    @Test
    fun askStopDoesNothingWhenNothingRuns() = runTest {
        val viewModel = viewModel()
        viewModel.await { it.model != null }
        viewModel.askStop()
        assertFalse(viewModel.state.value.confirmingStop)
    }

    @Test
    fun hostRefusingToStopSaysSo() = runTest {
        val host = FakeHost(tf2Running).apply { stopResult = false }
        val viewModel = viewModel(host)
        viewModel.await { it.model?.ui?.stoppable == true }
        viewModel.askStop()
        viewModel.confirmStop()
        val state = viewModel.await { it.message != null }
        assertEquals("Couldn't stop Team Fortress 2. Try again.", state.message)
        assertEquals("Resume", state.model?.ui?.label)
    }

    @Test
    fun unreachableHostWhileStoppingSaysSo() = runTest {
        val host = FakeHost(tf2Running).apply { stopFailure = java.io.IOException("down") }
        val viewModel = viewModel(host)
        viewModel.await { it.model?.ui?.stoppable == true }
        viewModel.askStop()
        viewModel.confirmStop()
        assertEquals("Couldn't stop Team Fortress 2. Try again.", viewModel.await { it.message != null }.message)
    }

    @Test
    fun packagesRecheckedOnResume() = runTest {
        moonlight = false
        steamLink = false
        val viewModel = viewModel()
        assertEquals("Can't stream", viewModel.await { it.model != null }.model?.ui?.label)
        moonlight = true
        viewModel.onResume()
        assertEquals("Play", viewModel.await { it.model?.ui?.label == "Play" }.model?.ui?.label)
    }

    @Test
    fun onlyOneLaunchRunsAtATime() = runTest {
        recordGate = CompletableDeferred()
        val viewModel = viewModel()
        viewModel.await { it.model != null }
        viewModel.play()
        viewModel.play()
        viewModel.pick(GameOption.STEAM_LINK)
        assertEquals(1, starter.started.size)
        recordGate?.complete(Unit)
    }

    @Test
    fun openMoonlightAndWakeActionsWaitForTheRunningJob() = runTest {
        recordGate = CompletableDeferred()
        val host = FakeHost(awake)
        val viewModel = viewModel(host)
        viewModel.await { it.model != null }
        viewModel.play()
        viewModel.runAction(GameAction.OPEN_MOONLIGHT)
        viewModel.runAction(GameAction.WAKE_PC)
        assertEquals(1, starter.started.size)
        assertEquals(0, host.wakeOnlyCalls)
        recordGate?.complete(Unit)
    }

    @Test
    fun missingHostAppWaitsForTheHostAppList() = runTest {
        val host = FakeHost(awake, initialApps = null)
        val viewModel = viewModel(host, key = "hostapp:doom")
        assertNull(viewModel.state.value.message)
        host.appList.value = listOf(tf2App)
        assertEquals(GAME_GONE_MESSAGE, viewModel.await { it.message != null }.message)
    }

    @Test
    fun missingSteamGameWaitsForSteamToBeReady() = runTest {
        val steam = FakeSteam(listOf(tf2), SteamStatus.Loading)
        val viewModel = viewModel(steam = steam, key = "steam:999")
        assertNull(viewModel.state.value.message)
        steam.status.value = SteamStatus.Ready
        assertEquals(GAME_GONE_MESSAGE, viewModel.await { it.message != null }.message)
    }
    @Test
    fun storeDataAndLibraryRowsReachThePage() = runTest {
        val third = com.garulf.overwatch.steam.SteamGame(400, "Portal", 10, 0, null)
        val fourth = com.garulf.overwatch.steam.SteamGame(500, "Half-Life", 5, 0, null)
        val steam = FakeSteam(listOf(tf2, portalGame, third, fourth))
        val tags = listOf(com.garulf.overwatch.steam.SteamTagWeight(1, 100))
        steam.infos.value = mapOf(
            440 to com.garulf.overwatch.steam.SteamStoreInfo(440, description = "Hats", developers = listOf("Valve"), tags = tags),
            620 to com.garulf.overwatch.steam.SteamStoreInfo(620, developers = listOf("Valve"), tags = tags),
            400 to com.garulf.overwatch.steam.SteamStoreInfo(400, developers = listOf("Valve")),
            500 to com.garulf.overwatch.steam.SteamStoreInfo(500, developers = listOf("Valve")),
        )
        steam.names.value = mapOf(1 to "Shooter")
        val viewModel = viewModel(steam = steam)
        testScheduler.advanceUntilIdle()
        val state = viewModel.state.value
        assertEquals("Hats", state.store?.description)
        assertEquals(mapOf(1 to "Shooter"), state.tagNames)
        assertEquals(listOf(MORE_LIKE_THIS_IN_LIBRARY, "Also by Valve"), state.sections.map { it.title })
        assertEquals(listOf("steam:620"), state.sections[0].entries.map { it.key })
        assertEquals(listOf(440), steam.storeRefreshes)
    }

    @Test
    fun theHeroAndPlayBarDoNotWaitForTheLibraryRows() = runTest {
        val steam = FakeSteam(listOf(tf2, portalGame))
        val tags = listOf(com.garulf.overwatch.steam.SteamTagWeight(1, 100))
        steam.infos.value = mapOf(
            440 to com.garulf.overwatch.steam.SteamStoreInfo(440, description = "Hats", tags = tags),
            620 to com.garulf.overwatch.steam.SteamStoreInfo(620, tags = tags),
        )
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        steam.storeInfosGate = gate
        val viewModel = viewModel(steam = steam)
        testScheduler.advanceUntilIdle()
        val first = viewModel.state.value
        assertEquals("steam:440", first.entry?.key)
        assertEquals("Play", first.model?.ui?.label)
        assertTrue(first.sections.isEmpty())
        gate.complete(Unit)
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(MORE_LIKE_THIS_IN_LIBRARY), viewModel.state.value.sections.map { it.title })
    }

    @Test
    fun moonlightMatchesFollowTheSteamIdWithoutChangingLaunchTargets() = runTest {
        val ids = MutableStateFlow(mapOf("team fortress 2" to 440))
        val matches = object : ArtMatches by NoArtMatches { override val matches = ids }
        val steam = FakeSteam(listOf(portalGame))
        val tags = listOf(com.garulf.overwatch.steam.SteamTagWeight(1, 100))
        steam.infos.value = mapOf(
            440 to com.garulf.overwatch.steam.SteamStoreInfo(440, description = "Hats", tags = tags),
            620 to com.garulf.overwatch.steam.SteamStoreInfo(620, description = "Portals", tags = tags),
        )
        val vm = viewModel(steam = steam, key = "hostapp:team-fortress-2", matches = matches)
        testScheduler.advanceUntilIdle()
        val matched = vm.state.value
        assertEquals("Hats", matched.store?.description)
        assertEquals(listOf("steam:620"), matched.sections.single().entries.map { it.key })
        assertEquals(GameOption.MOONLIGHT, matched.model?.ui?.default)
        assertNull(matched.entry?.steam)
        ids.value = mapOf("team fortress 2" to 620)
        testScheduler.advanceUntilIdle()
        assertEquals("Portals", vm.state.value.store?.description)
        assertTrue(vm.state.value.sections.isEmpty())
        ids.value = emptyMap()
        testScheduler.advanceUntilIdle()
        assertNull(vm.state.value.store)
        assertEquals(listOf(440, 620), steam.storeRefreshes)
    }

    @Test
    fun moonlightShowsTheCurrentSessionAndThisAppsHistory() = runTest {
        val desktop = HostApp("42", "Desktop", true)
        val host = FakeHost(HostState.Awake(info.copy(currentGame = "7"), paired = true), initialApps = listOf(desktop, tf2App))
        val history = LaunchStat("owner", "hostapp:desktop", 1000L, 4)
        val vm = viewModel(host, key = history.itemKey, launches = listOf(history.copy(itemKey = "steam:440"), history))
        testScheduler.advanceUntilIdle()
        val state = vm.state.value
        assertEquals(history, state.lastLaunch)
        assertEquals("Team Fortress 2", state.runningTitle)
        assertTrue(sessionSummary(state.entry!!, state)!!.contains("Team Fortress 2"))
        assertEquals(listOf("steam:440"), state.sections.single().entries.map { it.key })
        host.hostState.value = HostState.Awake(info.copy(currentGame = "42"), paired = true)
        testScheduler.advanceUntilIdle()
        assertTrue(sessionSummary(state.entry, vm.state.value)!!.contains("Resume"))
    }

    @Test
    fun unmatchedHostAppSkipsStoreLookup() = runTest {
        val steam = FakeSteam(emptyList())
        val viewModel = viewModel(steam = steam, key = "hostapp:team-fortress-2")
        testScheduler.advanceUntilIdle()
        assertTrue(viewModel.state.value.sections.isEmpty())
        assertTrue(steam.storeRefreshes.isEmpty())
    }
}
