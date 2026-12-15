package com.garulf.overwatch.games.ui

import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.games.GameFilter
import com.garulf.overwatch.games.GameLibrary
import com.garulf.overwatch.games.GameLists
import com.garulf.overwatch.games.play.GameLauncher
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.notify.NoticeTarget
import com.garulf.overwatch.notify.OwnEvent
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.steam.SteamStatus
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GamesViewModelTest {
    private val posted = mutableListOf<OwnEvent>()
    private val profile = ProfileId("owner")
    private val portal = SteamGame(620, "Portal 2", playtimeForeverMin = 60, playtime2WeeksMin = 0, lastPlayedAt = 500L)
    private val doom = HostApp("9", "DOOM", false)
    private val created = mutableListOf<GamesViewModel>()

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
        steam: FakeSteam = FakeSteam(listOf(tf2, portal)),
        pairedHostId: Flow<String?> = flowOf(null),
        lists: Flow<GameLists> = flowOf(GameLists()),
    ): GamesViewModel {
        val launcher = GameLauncher(host, RecordingStarter(), recorder = { _, _, _ -> }, findGame = { _, _ -> null }, clock = { Instant.EPOCH })
        val viewModel = GamesViewModel(
            profile, GameLibrary(steam, host, Dispatchers.Unconfined, lists = { lists }), steam, host, launcher, pairedHostId,
            workDispatcher = Dispatchers.Unconfined, notices = { posted += it },
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
        created += viewModel
        return viewModel
    }

    private suspend fun GamesViewModel.await(condition: (GamesUiState) -> Boolean): GamesUiState = state.first(condition)

    @Test
    fun filterChangesList() = runTest {
        val viewModel = viewModel()
        assertEquals(listOf("steam:620", "steam:440"), viewModel.await { it.games != null }.games!!.map { it.key })
        viewModel.setFilter(GameFilter.STREAMS)
        assertEquals(listOf("steam:440"), viewModel.await { it.filter == GameFilter.STREAMS }.games!!.map { it.key })
        viewModel.setFilter(GameFilter.RECENT)
        assertEquals(listOf("steam:440"), viewModel.await { it.filter == GameFilter.RECENT }.games!!.map { it.key })
    }

    @Test
    fun countsFromAllGames() = runTest {
        val host = FakeHost(awake, initialApps = listOf(tf2App, doom))
        val viewModel = viewModel(host)
        viewModel.setFilter(GameFilter.RECENT)
        val state = viewModel.await { it.filter == GameFilter.RECENT && it.games != null }
        assertEquals(3, state.total)
        assertEquals(mapOf(GameFilter.ALL to 3, GameFilter.INSTALLED to 0, GameFilter.STREAMS to 2, GameFilter.RECENT to 1), state.counts)
    }

    @Test
    fun removingTheLastHiddenGameReturnsToAllAndRestoresItsFavorite() = runTest {
        val lists = MutableStateFlow(GameLists(favorites = setOf("steam:440"), hidden = setOf("steam:440")))
        val viewModel = viewModel(lists = lists)
        val initial = viewModel.await { it.games != null }
        assertEquals(listOf("steam:620"), initial.games!!.map { it.key })
        assertEquals(1, initial.total)
        assertTrue(GameFilter.FAVORITES !in initial.counts)
        assertTrue(initial.hostAppTitles.isEmpty())
        viewModel.setFilter(GameFilter.HIDDEN)
        val hidden = viewModel.await { it.filter == GameFilter.HIDDEN }
        assertEquals(listOf("steam:440"), hidden.games!!.map { it.key })
        lists.value = lists.value.copy(hidden = emptySet())
        val restored = viewModel.await { it.total == 2 }
        assertEquals(GameFilter.ALL, restored.filter)
        assertTrue(GameFilter.HIDDEN !in restored.counts)
        assertEquals(1, restored.counts[GameFilter.FAVORITES])
        viewModel.setFilter(GameFilter.FAVORITES)
        assertEquals(listOf("steam:440"), viewModel.await { it.filter == GameFilter.FAVORITES }.games!!.map { it.key })
        lists.value = GameLists()
        assertEquals(GameFilter.ALL, viewModel.await { GameFilter.FAVORITES !in it.counts }.filter)
    }

    @Test
    fun notSetUpWithHostAppsStillLists() = runTest {
        val viewModel = viewModel(steam = FakeSteam(null, SteamStatus.NotSetUp))
        val state = viewModel.await { it.games != null }
        assertEquals(listOf("hostapp:team-fortress-2"), state.games!!.map { it.key })
        assertEquals(SteamStatus.NotSetUp, state.steam)
    }

    @Test
    fun nothingConnectedLeavesGamesNull() = runTest {
        val host = FakeHost(HostState.NotSetUp, initialApps = null)
        val viewModel = viewModel(host, FakeSteam(null, SteamStatus.NotSetUp))
        val state = viewModel.await { it.steam == SteamStatus.NotSetUp }
        assertNull(state.games)
        assertNull(state.total)
    }

    @Test
    fun openRefreshesWithFifteenMinutes() = runTest {
        val steam = FakeSteam(listOf(tf2))
        val host = FakeHost(awake)
        val viewModel = viewModel(host, steam)
        viewModel.onResume()
        assertEquals(listOf(15 * 60_000L), steam.refreshes)
        assertEquals(1, host.appRefreshes)
    }

    @Test
    fun asleepHostSkipsTheAppListRefresh() = runTest {
        val host = FakeHost(HostState.Asleep)
        viewModel(host).onResume()
        assertEquals(0, host.appRefreshes)
    }

    @Test
    fun resumeStartsPollingPauseStops() = runTest {
        val host = FakeHost(awake)
        val viewModel = viewModel(host)
        viewModel.onResume()
        viewModel.onPause()
        assertEquals(listOf("start", "stop"), host.pollers)
    }

    @Test
    fun wakePcCallsWakeOnly() = runTest {
        val host = FakeHost(HostState.Asleep)
        val viewModel = viewModel(host)
        viewModel.wakePc()
        assertEquals(1, host.wakeOnlyCalls)
        assertEquals(0, host.wakeCalls)
        assertNull(viewModel.state.value.message)
    }

    @Test
    fun wakeFailureShowsMessage() = runTest {
        val host = FakeHost(HostState.Asleep).apply { wakeOnlyResult = false }
        val viewModel = viewModel(host)
        viewModel.await { it.games != null }
        viewModel.wakePc()
        assertEquals(
            "testhost didn't wake. Check its power and Wake-on-LAN.",
            viewModel.await { it.message != null }.message,
        )
    }

    @Test
    fun wakeFailurePostsCouldntWake() = runTest {
        val host = FakeHost(HostState.Asleep).apply { wakeOnlyResult = false }
        val viewModel = viewModel(host)
        viewModel.await { it.games != null }
        viewModel.wakePc()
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
    fun hostStateReachesTheStrip() = runTest {
        val viewModel = viewModel(FakeHost(HostState.Asleep, canWakeNow = true))
        val state = viewModel.await { it.host == HostState.Asleep }
        assertEquals("testhost", state.hostName)
        assertTrue(state.canWake)
    }

    @Test
    fun hostIdPrefersThePairedHost() = runTest {
        val viewModel = viewModel(pairedHostId = flowOf("paired-id"))
        assertEquals("paired-id", viewModel.await { it.hostId != null }.hostId)
    }

    @Test
    fun hostIdFallsBackToTheAwakeHost() = runTest {
        val viewModel = viewModel()
        assertEquals(info.uniqueId, viewModel.await { it.hostId != null }.hostId)
    }

    @Test
    fun streamingTitleComesFromHostApps() = runTest {
        val streaming = HostState.Awake(info.copy(currentGame = "7"), paired = true)
        val viewModel = viewModel(FakeHost(streaming))
        assertEquals("Team Fortress 2", viewModel.await { it.hostAppTitles.isNotEmpty() }.hostAppTitles["7"])
    }
}
