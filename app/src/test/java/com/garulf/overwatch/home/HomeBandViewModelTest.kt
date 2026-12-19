package com.garulf.overwatch.home

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.StreamTarget
import com.garulf.overwatch.home.band.BandCard
import com.garulf.overwatch.home.band.BandRowKind
import com.garulf.overwatch.home.band.HomeRows
import com.garulf.overwatch.home.band.RowSource
import com.garulf.overwatch.home.band.BandTarget
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.watchlater.SavedTitle
import com.garulf.overwatch.watchlater.watchLaterCards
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
    private val games = MutableStateFlow<List<GameEntry>?>(emptyList())
    private val videos = MutableStateFlow<List<YouTubeVideo>?>(emptyList())
    private val tick = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }
    private val rows = MutableStateFlow(HomeRows())
    private var clock = NOW
    private val recentRefreshes = mutableListOf<Boolean>()
    private val openedPages = mutableListOf<Page>()
    private val played = mutableListOf<String>()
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

    private fun viewModel(
        games: Flow<List<GameEntry>?> = this.games,
        videos: Flow<List<YouTubeVideo>?> = this.videos,
        recent: Flow<List<PlexItem>> = this.recent,
        recommendations: Flow<YouTubeRecommendations> = flowOf(YouTubeRecommendations()),
        watchLater: Flow<List<BandCard>> = flowOf(emptyList()),
        canOpen: suspend () -> Boolean = { true },
    ) = HomeViewModel(
        watchLater = watchLater,
        canOpenSaved = { canOpen() },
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
        refreshRecent = { force -> recentRefreshes += force },
        bandTick = tick,
        homeRows = rows,
        recommendations = recommendations,
    )

    private fun TestScope.subscribed(vm: HomeViewModel) = vm.also {
        backgroundScope.launch(Dispatchers.Main) { it.band.collect {} }
        runCurrent()
    }

    private fun added(key: String, ago: Long, kind: PlexKind = PlexKind.MOVIE) =
        plexItem(key, kind).copy(addedAt = NOW - ago)

    @Test
    fun bandCombinesSources() = runTest {
        continueItems.tryEmit(emptyList())
        recent.value = listOf(added("r1", DAY))
        unwatched.value = listOf(added("u1", 10 * DAY))
        val vm = subscribed(viewModel())

        val band = vm.band.value
        assertEquals(listOf("plex:r1"), band.cards(BandRowKind.WHATS_NEW).map { it.key })
        assertEquals(listOf("plex:u1"), band.cards(BandRowKind.RECOMMENDED).map { it.key })
        assertEquals(listOf(BandRowKind.WHATS_NEW, BandRowKind.RECOMMENDED, BandRowKind.APPS), band.rows.map { it.kind })
    }

    @Test
    fun disabledSourcesDoNotBlockTheBandAndChangesApplyLive() = runTest {
        videos.value = listOf(YouTubeVideo("v1", ChannelId("c"), "Channel", "Title", NOW - DAY))
        unwatched.value = listOf(added("m1", 10 * DAY))
        rows.value = HomeRows(disabled = setOf(RowSource.NEW_PLEX, RowSource.MOVIES, RowSource.UNPINNED_APPS))
        val vm = subscribed(viewModel(recent = flow { awaitCancellation() }))
        backgroundScope.launch(Dispatchers.Main) { vm.appsRow.collect {} }
        runCurrent()
        assertEquals(listOf(BandRowKind.WHATS_NEW, BandRowKind.APPS), vm.band.value.rows.map { it.kind })
        assertEquals(listOf("youtube:v1"), vm.band.value.cards(BandRowKind.WHATS_NEW).map { it.key })
        assertEquals(emptyList<LaunchableApp>(), vm.appsRow.value)

        rows.value = HomeRows(hidden = setOf(BandRowKind.WHATS_NEW)).move(BandRowKind.APPS, -2)
        runCurrent()
        assertEquals(listOf(BandRowKind.APPS, BandRowKind.RECOMMENDED), vm.band.value.rows.map { it.kind })
        assertEquals(listOf(terminal), vm.appsRow.value)
        rows.value = HomeRows(hidden = BandRowKind.entries.toSet())
        runCurrent()
        assertTrue(vm.band.value.loaded && vm.band.value.rows.isEmpty())
    }

    @Test
    fun watchLaterFiltersSavedSourcesIndependentlyAndFollowsTheLiveOrder() = runTest {
        val video = "youtube/abcdefghijk"
        val movie = "movie/${"a".repeat(64)}/4"
        val show = "show/${"a".repeat(64)}/5"
        val titles = mapOf(video to SavedTitle("Video", 3), movie to SavedTitle("Movie", 2), show to SavedTitle("Show", 1))
        val saved = MutableStateFlow(watchLaterCards(titles, null, null))
        val vm = subscribed(viewModel(watchLater = saved))
        fun keys() = vm.band.value.cards(BandRowKind.WATCH_LATER).map { it.key }
        assertEquals(listOf(video, movie, show), keys())

        rows.value = HomeRows().enable(RowSource.SAVED_PLEX, false).move(BandRowKind.WATCH_LATER, 1)
        runCurrent()
        assertEquals(listOf(BandRowKind.APPS, BandRowKind.WATCH_LATER), vm.band.value.rows.map { it.kind })
        assertEquals(listOf(video), keys())
        rows.value = HomeRows().enable(RowSource.SAVED_YOUTUBE, false)
        runCurrent()
        assertEquals(listOf(movie, show), keys())
        rows.value = rows.value.enable(RowSource.SAVED_PLEX, false)
        runCurrent()
        assertEquals(listOf(BandRowKind.APPS), vm.band.value.rows.map { it.kind })
        assertEquals(0, saved.subscriptionCount.value)
        rows.value = HomeRows().show(BandRowKind.WATCH_LATER, false)
        runCurrent()
        assertEquals(0, saved.subscriptionCount.value)
        rows.value = HomeRows()
        runCurrent()
        assertEquals(listOf(video, movie, show), keys())
    }

    @Test
    fun watchLaterOpensVideosOutsideTheFeedAndDropsStaleActions() = runTest {
        val saved = MutableStateFlow(watchLaterCards(mapOf("youtube/abcdefghijk" to SavedTitle("Video", NOW)), null, null))
        val vm = subscribed(viewModel(watchLater = saved, canOpen = { saved.value.isNotEmpty() }))
        val card = vm.band.value.cards(BandRowKind.WATCH_LATER).single()
        vm.open(card)
        runCurrent()
        assertEquals(listOf("abcdefghijk"), played)
        saved.value = emptyList()
        vm.open(card)
        runCurrent()
        assertEquals(listOf("abcdefghijk"), played)
        assertTrue(vm.band.value.rows.none { it.kind == BandRowKind.WATCH_LATER })
    }

    @Test
    fun leavingHomeCancelsAPendingPlexLookup() = runTest {
        val card = watchLaterCards(mapOf("movie/${"a".repeat(64)}/4" to SavedTitle("Movie", NOW)), null, null).single()
        val result = kotlinx.coroutines.CompletableDeferred<Boolean>()
        val vm = viewModel(canOpen = { result.await() })
        vm.open(card)
        runCurrent()
        vm.cancelSavedOpen()
        result.complete(true)
        runCurrent()
        assertTrue(openedPages.isEmpty())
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
        runCurrent()

        assertEquals(listOf(Page.Details("9"), Page.Show("s1"), Page.Game("steam:620")), openedPages)
        assertEquals(listOf("v1"), played)
        assertEquals(1, started)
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
        clock += DAY
        tick.tryEmit(Unit)
        runCurrent()

        assertTrue(vm.band.value.cards(BandRowKind.WHATS_NEW).isNotEmpty())
        assertTrue(vm.band.value.cards(BandRowKind.RECOMMENDED).isNotEmpty())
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
        assertEquals(listOf("youtube:v1"), band.cards(BandRowKind.WHATS_NEW).map { it.key })
        assertEquals(listOf("game:steam:620"), band.cards(BandRowKind.RECOMMENDED).map { it.key })
    }

    @Test
    fun previewsPlayFromHomeAndGainChannelDetailsFromMatchingUploadsOnly() = runTest {
        continueItems.tryEmit(emptyList())
        val preview = YouTubeVideo("v1", ChannelId(""), null, "Title", 0, 90_000)
        val vm = subscribed(viewModel(recommendations = flowOf(YouTubeRecommendations(listOf(preview)))))
        vm.showRecommendations()
        runCurrent()

        fun picks() = vm.band.value.cards(BandRowKind.RECOMMENDED)
        assertEquals(listOf("youtube:v1"), picks().map { it.key })
        assertTrue(vm.band.value.cards(BandRowKind.WHATS_NEW).isEmpty())
        videos.value = listOf(
            YouTubeVideo("v2", ChannelId("other"), "Other", "Title", NOW),
            YouTubeVideo("v1", ChannelId("c"), "Channel", "Title", NOW - DAY),
        )
        runCurrent()
        assertEquals(listOf("youtube:v2", "youtube:v1"), vm.band.value.cards(BandRowKind.WHATS_NEW).map { it.key })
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
        fun picks() = vm.band.value.cards(BandRowKind.RECOMMENDED)

        vm.showRecommendations()
        runCurrent()
        assertTrue(picks().isEmpty())
        listings.value = YouTubeRecommendations(listOf(preview))
        runCurrent()
        val stale = picks().single().target
        listings.value = YouTubeRecommendations(videos = listOf(other), subscriptions = listOf(preview))
        runCurrent()
        assertEquals(listOf("youtube:v2"), picks().map { it.key })
        assertTrue(vm.band.value.cards(BandRowKind.WHATS_NEW).isEmpty())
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
        fun picks() = vm.band.value.cards(BandRowKind.RECOMMENDED)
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
        fun picks() = vm.band.value.cards(BandRowKind.RECOMMENDED)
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
        assertEquals(listOf("plex:u1"), vm.band.value.cards(BandRowKind.RECOMMENDED).map { it.key })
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
        assertEquals(listOf("plex:r1"), band.cards(BandRowKind.WHATS_NEW).map { it.key })
        assertEquals(listOf("plex:u1"), band.cards(BandRowKind.RECOMMENDED).map { it.key })
    }

    @Test
    fun throwingVideosFlowKeepsBand() = runTest {
        continueItems.tryEmit(emptyList())
        recent.value = listOf(added("r1", DAY))
        val vm = subscribed(viewModel(videos = flow { error("room is gone") }))

        assertEquals(listOf("plex:r1"), vm.band.value.cards(BandRowKind.WHATS_NEW).map { it.key })
    }

    @Test
    fun silentGamesFlowKeepsWhatsNew() = runTest {
        continueItems.tryEmit(emptyList())
        recent.value = listOf(added("r1", DAY))
        val vm = subscribed(viewModel(games = flow { awaitCancellation() }))

        advanceTimeBy(FIRST_EMISSION_WAIT_MS + 1)
        runCurrent()

        assertEquals(listOf("plex:r1"), vm.band.value.cards(BandRowKind.WHATS_NEW).map { it.key })
    }

    @Test
    fun silentVideosFlowKeepsRecommended() = runTest {
        continueItems.tryEmit(emptyList())
        unwatched.value = listOf(added("u1", 10 * DAY))
        val vm = subscribed(viewModel(videos = flow { awaitCancellation() }))

        advanceTimeBy(FIRST_EMISSION_WAIT_MS + 1)
        runCurrent()

        assertEquals(listOf("plex:u1"), vm.band.value.cards(BandRowKind.RECOMMENDED).map { it.key })
    }

    @Test
    fun throwingRecentFlowKeepsBand() = runTest {
        continueItems.tryEmit(emptyList())
        unwatched.value = listOf(added("u1", 10 * DAY))
        val vm = subscribed(viewModel(recent = flow { error("cache is gone") }))

        assertEquals(listOf("plex:u1"), vm.band.value.cards(BandRowKind.RECOMMENDED).map { it.key })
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
    fun tickRollsDateLabelsOver() = runTest {
        continueItems.tryEmit(emptyList())
        recent.value = listOf(added("r1", 1_000L))
        val vm = subscribed(viewModel())
        assertEquals("Today", vm.band.value.cards(BandRowKind.WHATS_NEW).single().dateLabel)

        clock += 10 * 60 * 60_000L
        runCurrent()
        assertEquals("Today", vm.band.value.cards(BandRowKind.WHATS_NEW).single().dateLabel)

        tick.tryEmit(Unit)
        runCurrent()

        assertEquals("Yesterday", vm.band.value.cards(BandRowKind.WHATS_NEW).single().dateLabel)
    }
}
