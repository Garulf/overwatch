package com.garulf.overwatch.home

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.StreamTarget
import com.garulf.overwatch.household.HOUSEHOLD_POLL_MS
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
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.weather.WeatherState
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeRecommendations
import com.garulf.overwatch.youtube.YouTubeVideo
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
    private val games = MutableStateFlow<List<GameEntry>?>(emptyList())
    private val videos = MutableStateFlow<List<YouTubeVideo>?>(emptyList())
    private val tick = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }
    private var clock = NOW
    private var householdStops = 0
    private val householdCollections = mutableListOf<String>()
    private val recentRefreshes = mutableListOf<Boolean>()
    private val openedPages = mutableListOf<Page>()
    private val played = mutableListOf<String>()
    private var householdOpened = 0
    private var handoffPending = false

    private val scheduler = TestCoroutineScheduler()

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher(scheduler))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val recordedHousehold: Flow<HouseholdState> = flow {
        householdCollections += "collected"
        emitAll(householdState)
    }.onCompletion { householdStops++ }

    private fun viewModel(
        games: Flow<List<GameEntry>?> = this.games,
        videos: Flow<List<YouTubeVideo>?> = this.videos,
        recent: Flow<List<PlexItem>> = this.recent,
        household: Flow<HouseholdState> = recordedHousehold,
        recommendations: Flow<YouTubeRecommendations> = flowOf(YouTubeRecommendations()),
    ) = HomeViewModel(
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
        now = { clock },
        playVideo = { played += it.videoId; com.garulf.overwatch.youtube.play.VideoLaunch.Started },
        computeDispatcher = UnconfinedTestDispatcher(scheduler),
        games = games,
        videos = videos,
        recent = recent,
        unwatched = unwatched,
        household = household,
        profileCount = profileCount,
        refreshRecent = { force -> recentRefreshes += force },
        openHousehold = { householdOpened++ },
        bandTick = tick,
        recommendations = recommendations,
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
        val shelfStates = mutableListOf<HomeUiState>()
        backgroundScope.launch(Dispatchers.Main) { vm.state.collect { shelfStates += it } }
        subscribed(vm)
        val before = vm.state.value
        val emissions = shelfStates.size

        recent.value = listOf(added("r1", DAY))
        unwatched.value = listOf(added("u1", 10 * DAY))
        householdState.value = HouseholdState(listOf(other("sam")), partial = false)
        profileCount.value = 3
        clock += DAY
        tick.tryEmit(Unit)
        runCurrent()

        assertTrue(vm.band.value.cards.getValue(BandTab.WHATS_NEW).isNotEmpty())
        assertTrue(vm.band.value.cards.getValue(BandTab.HOUSEHOLD).isNotEmpty())
        assertSame(before, vm.state.value)
        assertEquals(emissions, shelfStates.size)
    }

    @Test
    fun gamesAndVideosReachTheBand() = runTest {
        continueItems.tryEmit(emptyList())
        games.value = listOf(
            GameEntry("steam:620", "Portal 2", SteamGame(620, "Portal 2", 600, 0, NOW - 20 * DAY), null, StreamTarget.None),
        )
        videos.value = listOf(YouTubeVideo("v1", ChannelId("c"), "Channel", "Title", NOW - DAY))
        val vm = subscribed(viewModel())

        val band = vm.band.value
        assertEquals(listOf("youtube:v1"), band.cards.getValue(BandTab.WHATS_NEW).map { it.key })
        assertEquals(listOf("game:steam:620"), band.cards.getValue(BandTab.RECOMMENDED).map { it.key })
    }

    @Test
    fun previewsPlayFromHomeAndGainChannelDetailsFromMatchingUploadsOnly() = runTest {
        continueItems.tryEmit(emptyList())
        val preview = YouTubeVideo("v1", ChannelId(""), null, "Title", 0, 90_000)
        val vm = subscribed(viewModel(recommendations = flowOf(YouTubeRecommendations(listOf(preview)))))
        vm.showRecommendations()
        runCurrent()

        fun picks() = vm.band.value.cards.getValue(BandTab.RECOMMENDED)
        assertEquals(listOf("youtube:v1"), picks().map { it.key })
        assertTrue(vm.band.value.cards.getValue(BandTab.WHATS_NEW).isEmpty())
        videos.value = listOf(
            YouTubeVideo("v2", ChannelId("other"), "Other", "Title", NOW),
            YouTubeVideo("v1", ChannelId("c"), "Channel", "Title", NOW - DAY),
        )
        runCurrent()
        assertEquals(listOf("youtube:v2", "youtube:v1"), vm.band.value.cards.getValue(BandTab.WHATS_NEW).map { it.key })
        val target = picks().single().target as BandTarget.Play
        assertEquals(preview.copy(channelId = ChannelId("c"), channelTitle = "Channel"), target.video)
        vm.open(target)
        runCurrent()
        assertEquals(listOf("v1"), played)
    }

    @Test
    fun homeFollowsLivePicksAndRejectsStaleCardsEvenWhenTheVideoMovesToSubscriptions() = runTest {
        continueItems.tryEmit(emptyList())
        val preview = YouTubeVideo("v1", ChannelId(""), null, "Title", 0)
        val other = preview.copy(videoId = "v2", title = "Other")
        val listings = MutableStateFlow(YouTubeRecommendations())
        val vm = subscribed(viewModel(recommendations = listings))
        fun picks() = vm.band.value.cards.getValue(BandTab.RECOMMENDED)

        vm.showRecommendations()
        runCurrent()
        assertTrue(picks().isEmpty())
        listings.value = YouTubeRecommendations(listOf(preview))
        runCurrent()
        val stale = picks().single().target
        listings.value = YouTubeRecommendations(videos = listOf(other), subscriptions = listOf(preview))
        runCurrent()
        assertEquals(listOf("youtube:v2"), picks().map { it.key })
        assertTrue(vm.band.value.cards.getValue(BandTab.WHATS_NEW).isEmpty())
        vm.open(stale)
        runCurrent()
        assertTrue(played.isEmpty())

        vm.open(picks().single().target)
        vm.hideRecommendations()
        runCurrent()
        assertTrue(played.isEmpty())
        assertTrue(picks().isEmpty())
        assertEquals(0, listings.subscriptionCount.value)
    }

    @Test
    fun leavingHomeClearsPreviewsAndReturningChecksAccessAgain() = runTest {
        continueItems.tryEmit(emptyList())
        unwatched.value = listOf(added("u1", 10 * DAY))
        val preview = YouTubeVideo("v1", ChannelId(""), null, "Title", 0)
        var loads = 0
        val vm = subscribed(viewModel(recommendations = flow {
            when (++loads) {
                1 -> emit(YouTubeRecommendations(listOf(preview)))
                2 -> emit(YouTubeRecommendations(note = "Access revoked"))
                else -> throw SecurityException()
            }
        }))
        fun picks() = vm.band.value.cards.getValue(BandTab.RECOMMENDED)
        assertEquals(0, loads)
        vm.showRecommendations()
        runCurrent()
        val stale = picks().single { it.key == "youtube:v1" }.target
        vm.hideRecommendations()
        vm.open(stale)
        runCurrent()
        assertTrue(played.isEmpty())
        assertEquals(listOf("plex:u1"), picks().map { it.key })
        repeat(2) {
            vm.showRecommendations()
            runCurrent()
            assertEquals(listOf("plex:u1"), picks().map { it.key })
            vm.hideRecommendations()
        }
        assertEquals(3, loads)
    }

    @Test
    fun losingListingsAccessWhileHomeIsVisibleDropsOnlyYouTubePicks() = runTest {
        continueItems.tryEmit(emptyList())
        unwatched.value = listOf(added("u1", 10 * DAY))
        val preview = YouTubeVideo("v1", ChannelId(""), null, "Title", 0)
        val access = MutableStateFlow(true)
        val vm = subscribed(viewModel(recommendations = access.map { allowed ->
            if (!allowed) throw SecurityException()
            YouTubeRecommendations(listOf(preview))
        }))
        fun picks() = vm.band.value.cards.getValue(BandTab.RECOMMENDED)
        vm.showRecommendations()
        runCurrent()
        val stale = picks().single { it.key == "youtube:v1" }.target
        access.value = false
        runCurrent()
        assertEquals(listOf("plex:u1"), picks().map { it.key })
        vm.open(stale)
        runCurrent()
        assertTrue(played.isEmpty())
    }

    @Test
    fun pendingPreviewsDoNotDelayHomeAndAreCancelledOnExit() = runTest {
        continueItems.tryEmit(emptyList())
        unwatched.value = listOf(added("u1", 10 * DAY))
        var cancelled = false
        val vm = subscribed(viewModel(recommendations = flow {
            try {
                awaitCancellation()
            } finally {
                cancelled = true
            }
        }))
        vm.showRecommendations()
        runCurrent()
        assertEquals(listOf("plex:u1"), vm.band.value.cards.getValue(BandTab.RECOMMENDED).map { it.key })
        vm.hideRecommendations()
        runCurrent()
        assertTrue(cancelled)
    }

    @Test
    fun throwingGamesFlowKeepsBand() = runTest {
        continueItems.tryEmit(emptyList())
        recent.value = listOf(added("r1", DAY))
        unwatched.value = listOf(added("u1", 10 * DAY))
        val vm = subscribed(viewModel(games = flow { error("room is gone") }))

        val band = vm.band.value
        assertEquals(listOf("plex:r1"), band.cards.getValue(BandTab.WHATS_NEW).map { it.key })
        assertEquals(listOf("plex:u1"), band.cards.getValue(BandTab.RECOMMENDED).map { it.key })
    }

    @Test
    fun throwingVideosFlowKeepsBand() = runTest {
        continueItems.tryEmit(emptyList())
        recent.value = listOf(added("r1", DAY))
        val vm = subscribed(viewModel(videos = flow { error("room is gone") }))

        assertEquals(listOf("plex:r1"), vm.band.value.cards.getValue(BandTab.WHATS_NEW).map { it.key })
    }

    @Test
    fun silentGamesFlowKeepsWhatsNew() = runTest {
        continueItems.tryEmit(emptyList())
        recent.value = listOf(added("r1", DAY))
        val vm = subscribed(viewModel(games = flow { awaitCancellation() }))

        advanceTimeBy(FIRST_EMISSION_WAIT_MS + 1)
        runCurrent()

        assertEquals(listOf("plex:r1"), vm.band.value.cards.getValue(BandTab.WHATS_NEW).map { it.key })
    }

    @Test
    fun silentVideosFlowKeepsRecommended() = runTest {
        continueItems.tryEmit(emptyList())
        unwatched.value = listOf(added("u1", 10 * DAY))
        val vm = subscribed(viewModel(videos = flow { awaitCancellation() }))

        advanceTimeBy(FIRST_EMISSION_WAIT_MS + 1)
        runCurrent()

        assertEquals(listOf("plex:u1"), vm.band.value.cards.getValue(BandTab.RECOMMENDED).map { it.key })
    }

    @Test
    fun throwingRecentFlowKeepsBand() = runTest {
        continueItems.tryEmit(emptyList())
        unwatched.value = listOf(added("u1", 10 * DAY))
        val vm = subscribed(viewModel(recent = flow { error("cache is gone") }))

        assertEquals(listOf("plex:u1"), vm.band.value.cards.getValue(BandTab.RECOMMENDED).map { it.key })
    }

    @Test
    fun throwingHouseholdKeepsBand() = runTest {
        continueItems.tryEmit(emptyList())
        recent.value = listOf(added("r1", DAY))
        val vm = subscribed(viewModel(household = flow { error("poll failed") }))

        val band = vm.band.value
        assertEquals(listOf("plex:r1"), band.cards.getValue(BandTab.WHATS_NEW).map { it.key })
        assertTrue(band.cards.getValue(BandTab.HOUSEHOLD).isEmpty())
    }

    @Test
    fun bandIsNotLoadedUntilItsSourcesAnswer() = runTest {
        continueItems.tryEmit(emptyList())
        val vm = viewModel()
        assertEquals(false, vm.band.value.loaded)

        subscribed(vm)

        assertEquals(true, vm.band.value.loaded)
    }

    @Test
    fun householdRetriesAfterTheSourceThrows() = runTest {
        continueItems.tryEmit(emptyList())
        var attempts = 0
        val flaky = flow<HouseholdState> {
            if (attempts++ == 0) error("room failed")
            emit(HouseholdState(listOf(other("sam")), partial = false))
        }
        val vm = subscribed(viewModel(household = flaky))
        assertTrue(vm.band.value.cards.getValue(BandTab.HOUSEHOLD).isEmpty())

        advanceTimeBy(HOUSEHOLD_POLL_MS + 1)
        runCurrent()

        assertEquals(2, attempts)
        assertEquals(listOf("household:sam"), vm.band.value.cards.getValue(BandTab.HOUSEHOLD).map { it.key })
    }

    @Test
    fun householdKeepsPollingWhenProfilesGoFromTwoToThree() = runTest {
        continueItems.tryEmit(emptyList())
        subscribed(viewModel())
        assertEquals(1, householdCollections.size)

        profileCount.value = 3
        runCurrent()

        assertEquals(1, householdCollections.size)
        assertEquals(0, householdStops)
    }

    @Test
    fun householdStopsPollingWhenProfilesGoFromTwoToOne() = runTest {
        continueItems.tryEmit(emptyList())
        householdState.value = HouseholdState(listOf(other("sam")), partial = false)
        val vm = subscribed(viewModel())
        assertEquals(1, householdCollections.size)
        assertEquals(0, householdStops)

        profileCount.value = 1
        runCurrent()

        assertEquals(1, householdStops)
        assertEquals(listOf(BandTab.WHATS_NEW, BandTab.RECOMMENDED), vm.band.value.tabs)
        assertTrue(vm.band.value.cards.getValue(BandTab.HOUSEHOLD).isEmpty())
    }

    @Test
    fun tickRollsDateLabelsOver() = runTest {
        continueItems.tryEmit(emptyList())
        recent.value = listOf(added("r1", 1_000L))
        val vm = subscribed(viewModel())
        assertEquals("Today", vm.band.value.cards.getValue(BandTab.WHATS_NEW).single().dateLabel)

        clock += 10 * 60 * 60_000L
        runCurrent()
        assertEquals("Today", vm.band.value.cards.getValue(BandTab.WHATS_NEW).single().dateLabel)

        tick.tryEmit(Unit)
        runCurrent()

        assertEquals("Yesterday", vm.band.value.cards.getValue(BandTab.WHATS_NEW).single().dateLabel)
    }
}
