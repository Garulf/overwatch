package com.garulf.overwatch.home

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.household.HouseholdActivity
import com.garulf.overwatch.household.HouseholdCard
import com.garulf.overwatch.household.HouseholdState
import com.garulf.overwatch.household.LastLaunch
import com.garulf.overwatch.home.band.BandTab
import com.garulf.overwatch.home.band.BandTarget
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.weather.WeatherState
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private val NOW = Instant.parse("2026-12-10T15:00:00Z").toEpochMilli()
private const val DAY = 24 * 60 * 60_000L

@OptIn(ExperimentalCoroutinesApi::class)
class HomeBandViewModelTest {
    private val terminal = LaunchableApp("com.example.term", "Term.Main", "Term", isLeanback = false)
    private val apps = MutableStateFlow<List<LaunchableApp>?>(listOf(terminal))
    private val continueItems = MutableSharedFlow<List<PlexItem>>(replay = 1)
    private val recent = MutableStateFlow<List<PlexItem>>(emptyList())
    private val unwatched = MutableStateFlow<List<PlexItem>>(emptyList())
    private val householdState = MutableStateFlow(HouseholdState(emptyList(), partial = false))
    private val profileCount = MutableStateFlow(2)
    private val householdCollections = mutableListOf<String>()
    private val recentRefreshes = mutableListOf<Boolean>()
    private val openedPages = mutableListOf<Page>()
    private val played = mutableListOf<String>()
    private var householdOpened = 0
    private var handoffPending = false

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val recordedHousehold: Flow<HouseholdState> = flow {
        householdCollections += "collected"
        emitAll(householdState)
    }

    private fun viewModel() = HomeViewModel(
        apps = apps,
        launchStats = MutableStateFlow<List<LaunchStat>>(emptyList()),
        appPrefs = MutableStateFlow<List<AppPref>>(emptyList()),
        weather = MutableStateFlow(WeatherState(null, null, TemperatureUnit.CELSIUS)),
        lowEffects = MutableStateFlow(false),
        launchApp = { error("not used") },
        refreshWeather = {},
        zone = { ZoneOffset.UTC },
        continueWatching = continueItems,
        handoffStarted = { handoffPending.also { handoffPending = false } },
        openPage = { openedPages += it },
        now = { NOW },
        playVideo = { played += it.videoId; com.garulf.overwatch.youtube.play.VideoLaunch.Started },
        computeDispatcher = Dispatchers.Unconfined,
        recent = recent,
        unwatched = unwatched,
        household = recordedHousehold,
        profileCount = profileCount,
        refreshRecent = { force -> recentRefreshes += force },
        openHousehold = { householdOpened++ },
    )

    private fun TestScope.subscribed(vm: HomeViewModel) = vm.also {
        backgroundScope.launch(Dispatchers.Main) { it.band.collect {} }
        runCurrent()
    }

    private fun added(key: String, ago: Long, kind: PlexKind = PlexKind.MOVIE) =
        plexItem(key, kind).copy(addedAt = NOW - ago)

    private fun other(name: String) = HouseholdCard(
        Profile(ProfileId(name), name, AvatarArt.ORBIT, AccentColor.BLUE, pinHash = null, plexUser = null),
        you = false,
        activity = HouseholdActivity.LastHere(LastLaunch("Zelda", NOW)),
    )

    @Test
    fun bandCombinesSources() = runTest {
        continueItems.tryEmit(emptyList())
        recent.value = listOf(added("r1", DAY))
        unwatched.value = listOf(added("u1", 10 * DAY))
        householdState.value = HouseholdState(listOf(other("sam")), partial = false)
        val vm = subscribed(viewModel())

        val band = vm.band.value
        assertEquals(listOf("plex:r1"), band.cards.getValue(BandTab.WHATS_NEW).map { it.key })
        assertEquals(listOf("plex:u1"), band.cards.getValue(BandTab.RECOMMENDED).map { it.key })
        assertEquals(listOf("household:sam"), band.cards.getValue(BandTab.HOUSEHOLD).map { it.key })
        assertEquals(listOf(BandTab.WHATS_NEW, BandTab.HOUSEHOLD, BandTab.RECOMMENDED), band.tabs)
    }

    @Test
    fun bandWaitsForShelfBeforeHousehold() = runTest {
        apps.value = null
        continueItems.tryEmit(emptyList())
        subscribed(viewModel())
        assertEquals(0, householdCollections.size)

        apps.value = listOf(terminal)
        runCurrent()

        assertEquals(1, householdCollections.size)
    }

    @Test
    fun householdNotCollectedWithOneProfile() = runTest {
        continueItems.tryEmit(emptyList())
        profileCount.value = 1
        subscribed(viewModel())
        assertEquals(0, householdCollections.size)

        profileCount.value = 2
        runCurrent()

        assertEquals(1, householdCollections.size)
    }

    @Test
    fun onResumeRefreshesRecent() = runTest {
        val vm = viewModel()

        vm.onResume()
        runCurrent()

        assertEquals(listOf(false), recentRefreshes)
    }

    @Test
    fun handoffForcesRecentRefresh() = runTest {
        handoffPending = true
        val vm = viewModel()

        vm.onResume()
        runCurrent()

        assertEquals(listOf(true), recentRefreshes)
    }

    @Test
    fun openBandTargetRoutes() = runTest {
        val vm = viewModel()
        val video = YouTubeVideo("v1", ChannelId("c"), "Channel", "Title", NOW)

        vm.open(BandTarget.Open(Page.Details("9")))
        vm.open(BandTarget.Open(Page.Show("s1")))
        vm.open(BandTarget.Open(Page.Game("steam:620")))
        var started = 0
        vm.open(BandTarget.Play(video)) { started++ }
        vm.open(BandTarget.Household)
        runCurrent()

        assertEquals(listOf(Page.Details("9"), Page.Show("s1"), Page.Game("steam:620")), openedPages)
        assertEquals(listOf("v1"), played)
        assertEquals(1, started)
        assertEquals(1, householdOpened)
    }

    @Test
    fun bandChangeDoesNotChangeShelfState() = runTest {
        continueItems.tryEmit(emptyList())
        val vm = viewModel()
        backgroundScope.launch(Dispatchers.Main) { vm.state.collect {} }
        subscribed(vm)
        val before = vm.state.value

        recent.value = listOf(added("r1", DAY))
        unwatched.value = listOf(added("u1", 10 * DAY))
        runCurrent()

        assertTrue(vm.band.value.cards.getValue(BandTab.WHATS_NEW).isNotEmpty())
        assertSame(before, vm.state.value)
    }
}
