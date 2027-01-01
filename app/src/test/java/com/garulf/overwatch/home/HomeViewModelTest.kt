package com.garulf.overwatch.home

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.play.MOONLIGHT_PACKAGE
import com.garulf.overwatch.games.steamEntry
import com.garulf.overwatch.shelf.GameShelfEntry
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.plex.CONTINUE_MAX_AGE_MS
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.shelf.MediaShelfEntry
import com.garulf.overwatch.shelf.ResumeShelfEntry
import com.garulf.overwatch.shelf.ShelfEntry
import com.garulf.overwatch.shelf.withResumeCard
import com.garulf.overwatch.sync.media.BUILT_IN_PLEX
import com.garulf.overwatch.sync.media.ResumeCard
import com.garulf.overwatch.shelf.VideoShelfEntry
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeRecommendations
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.history.HistoryEntry
import com.garulf.overwatch.youtube.history.HistoryState
import com.garulf.overwatch.youtube.history.RecentVideo
import com.garulf.overwatch.youtube.itemKey
import com.garulf.overwatch.youtube.play.VideoLaunch
import com.garulf.overwatch.youtube.play.YOUTUBE_TV_PACKAGE
import com.garulf.overwatch.weather.WeatherState
import com.garulf.overwatch.ui.DEFAULT_MESSAGE_MS
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private val plex = LaunchableApp("com.plexapp.android", "Plex.Main", "Plex", isLeanback = true)
    private val termux = LaunchableApp("com.termux", "Termux.Main", "Termux", isLeanback = false)
    private val asphalt = LaunchableApp("com.gameloft.asphalt", "Main", "Asphalt 9", isLeanback = true, isGame = true)
    private val moonlight = LaunchableApp(MOONLIGHT_PACKAGE, "Main", "Moonlight", isLeanback = true, isGame = true)
    private val youtube = LaunchableApp(YOUTUBE_TV_PACKAGE, "YouTube.Main", "YouTube", isLeanback = true)

    private val apps = MutableStateFlow<List<LaunchableApp>?>(listOf(plex, termux))
    private val stats = MutableStateFlow(
        listOf(LaunchStat("owner", plex.itemKey, 2, 1), LaunchStat("owner", termux.itemKey, 1, 1))
    )
    private val prefs = MutableStateFlow<List<AppPref>>(emptyList())
    private val weather = MutableStateFlow(WeatherState(null, null, TemperatureUnit.CELSIUS))
    private val lowEffects = MutableStateFlow(false)
    private var launchResult: LaunchResult = LaunchResult.Started

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private var appRefreshes = 0
    private var plexRefreshes = 0
    private var forcedRefreshes = 0
    private var handoffPending = false
    private val continueItems = MutableSharedFlow<List<PlexItem>>(replay = 1)
    private val openedPages = mutableListOf<Page>()
    private var launched = 0
    private val gameList = MutableStateFlow<List<GameEntry>?>(emptyList())
    private var gamesFlow: kotlinx.coroutines.flow.Flow<List<GameEntry>?> = gameList
    private val steamRefreshes = mutableListOf<Boolean>()
    private var gameLaunchPending = false
    private val videoList = MutableStateFlow<List<YouTubeVideo>?>(emptyList())
    private var videosFlow: kotlinx.coroutines.flow.Flow<List<YouTubeVideo>?> = videoList
    private val youtubeRefreshes = mutableListOf<String>()
    private var youtubeRefreshFails = false
    private var videoLaunch: VideoLaunch = VideoLaunch.Started
    private var videoThrows = false
    private val played = mutableListOf<String>()
    private val resumed = mutableListOf<Pair<String, Long>>()
    private val history = MutableStateFlow(HistoryState())
    private val paired = MutableStateFlow(emptyList<RecentVideo>())
    private val previews = MutableStateFlow(YouTubeRecommendations())

    private val preferences = MutableStateFlow(RecentPreferences())
    private val plexStarts = mutableListOf<PlexItem>()
    private var canStartPlex = true

    private var refreshContinue: suspend (Long) -> Unit = {}

    private fun viewModel() = HomeViewModel(
        refreshContinue = refreshContinue,
        preferences = preferences,
        resumePlex = { plexStarts += it; canStartPlex },
        apps = apps,
        launchStats = stats,
        appPrefs = prefs,
        weather = weather,
        lowEffects = lowEffects,
        launchApp = { launched++; launchResult },
        refreshWeather = {},
        refreshApps = { appRefreshes++ },
        zone = { ZoneOffset.UTC },
        continueWatching = continueItems,
        refreshPlex = { force -> plexRefreshes++; if (force) forcedRefreshes++ },
        handoffStarted = { handoffPending.also { handoffPending = false } },
        openPage = { openedPages += it },
        now = { 1_000L },
        games = gamesFlow,
        refreshSteam = { force -> steamRefreshes += force },
        gameStarted = { gameLaunchPending.also { gameLaunchPending = false } },
        videos = videosFlow,
        refreshYouTube = {
            youtubeRefreshes += "youtube"
            if (youtubeRefreshFails) error("feed down")
        },
        playVideo = { played += it.videoId; if (videoThrows) error("intent failed"); videoLaunch },
        history = history,
        pairedVideos = paired,
        recommendations = previews,
        resumeVideo = { video, position -> resumed += video.videoId to position; videoLaunch },
        computeDispatcher = Dispatchers.Unconfined,
    )

    private fun TestScope.subscribed(vm: HomeViewModel, withContinue: Boolean = true) = vm.also {
        if (withContinue) continueItems.tryEmit(emptyList())
        backgroundScope.launch(Dispatchers.Main) { it.state.collect {} }
        runCurrent()
    }

    @Test
    fun shelfUpdatesWhenAppRemoved() = runTest {
        continueItems.tryEmit(emptyList())
        val vm = subscribed(viewModel())
        assertEquals(listOf(plex, termux), vm.state.value.shelf?.map { (it as ShelfEntry).app })

        apps.value = listOf(plex)
        runCurrent()

        assertEquals(listOf(plex), vm.state.value.shelf?.map { (it as ShelfEntry).app })
    }

    @Test
    fun notFoundShowsMessage() = runTest {
        launchResult = LaunchResult.NotFound
        val vm = subscribed(viewModel())

        vm.open(ShelfEntry(termux, lastLaunchedAt = null, pinned = false))
        runCurrent()
        assertEquals("That app is no longer installed.", vm.state.value.message)

        advanceTimeBy(DEFAULT_MESSAGE_MS + 1)
        runCurrent()
        assertNull(vm.state.value.message)
    }

    @Test
    fun appsRowFollowsStatsAndPrefs() = runTest {
        val vm = viewModel()
        backgroundScope.launch(Dispatchers.Main) { vm.appsRow.collect {} }
        runCurrent()
        assertEquals(listOf(plex, termux), vm.appsRow.value)

        stats.value = listOf(LaunchStat("owner", termux.itemKey, 10L, 4), LaunchStat("owner", plex.itemKey, 20L, 1))
        runCurrent()
        assertEquals(listOf(termux, plex), vm.appsRow.value)

        prefs.value = listOf(AppPref("owner", plex.packageName, pinned = true, hidden = false, pinOrder = 0))
        runCurrent()
        assertEquals(listOf(plex, termux), vm.appsRow.value)

        prefs.value = prefs.value + AppPref("owner", termux.packageName, pinned = false, hidden = true, pinOrder = 0)
        runCurrent()
        assertEquals(listOf(plex), vm.appsRow.value)
    }

    @Test
    fun appsRowIsNullWhileAppsLoad() = runTest {
        apps.value = null
        val vm = viewModel()
        backgroundScope.launch(Dispatchers.Main) { vm.appsRow.collect {} }
        runCurrent()
        assertNull(vm.appsRow.value)
    }

    @Test
    fun openAppLaunchesIt() = runTest {
        val vm = subscribed(viewModel())
        var started = 0
        vm.openApp(termux) { started++ }
        runCurrent()
        assertEquals(1, launched)
        assertEquals(1, started)
    }

    @Test
    fun androidGamesOpenTheirPageInsteadOfLaunching() = runTest {
        val vm = subscribed(viewModel())
        var started = 0
        vm.openApp(asphalt) { started++ }
        vm.open(ShelfEntry(asphalt, lastLaunchedAt = 1, pinned = false)) { started++ }
        runCurrent()
        assertEquals(listOf<Page>(Page.AndroidGame("com.gameloft.asphalt"), Page.AndroidGame("com.gameloft.asphalt")), openedPages)
        assertEquals(0, launched)
        assertEquals(0, started)
    }

    @Test
    fun moonlightStillLaunchesThoughItIsFlaggedAsAGame() = runTest {
        val vm = subscribed(viewModel())
        vm.open(ShelfEntry(moonlight, lastLaunchedAt = 1, pinned = false))
        runCurrent()
        assertEquals(1, launched)
        assertEquals(emptyList<Page>(), openedPages)
    }

    @Test
    fun openAppNotFoundShowsMessage() = runTest {
        launchResult = LaunchResult.NotFound
        val vm = subscribed(viewModel())
        var started = 0
        vm.openApp(termux) { started++ }
        runCurrent()
        assertEquals(0, started)
        assertEquals(APP_NOT_INSTALLED_MESSAGE, vm.state.value.message)
    }

    @Test
    fun onStartedRunsOnlyWhenTheAppStarts() = runTest {
        val vm = subscribed(viewModel())
        val entry = ShelfEntry(termux, lastLaunchedAt = null, pinned = false)
        var started = 0

        launchResult = LaunchResult.NotFound
        vm.open(entry) { started++ }
        runCurrent()
        assertEquals(0, started)

        launchResult = LaunchResult.Started
        vm.open(entry) { started++ }
        runCurrent()
        assertEquals(1, started)
    }

    @Test
    fun resumeRefreshesAppsWhileTheListIsMissing() = runTest {
        apps.value = null
        val vm = viewModel()

        vm.onResume()
        runCurrent()

        assertEquals(1, appRefreshes)
    }

    @Test
    fun resumeLeavesLoadedAppsAlone() = runTest {
        val vm = viewModel()

        vm.onResume()
        runCurrent()

        assertEquals(0, appRefreshes)
    }

    @Test
    fun statLineUsesLastOpened() {
        val now = Instant.parse("2026-12-08T15:00:00Z")
        val opened = now.minus(Duration.ofHours(2)).toEpochMilli()
        val entry = ShelfEntry(plex, lastLaunchedAt = opened, pinned = false)
        assertEquals("LAST OPENED 2 HRS AGO", viewModel().statLine(entry, now))
    }

    private fun labelsOf(vm: HomeViewModel) = vm.state.value.shelf?.map {
        when (it) {
            is ResumeShelfEntry -> it.card.title
            is ShelfEntry -> it.app.label
            is MediaShelfEntry -> "m" + it.item.ratingKey
            is GameShelfEntry -> "g" + it.entry.key.substringAfter(':')
            is VideoShelfEntry -> "v" + it.video.videoId
        }
    }

    @Test
    fun shelfWaitsForContinueWatching() = runTest {
        val vm = subscribed(viewModel(), withContinue = false)
        assertNull(vm.state.value.shelf)

        continueItems.tryEmit(emptyList())
        runCurrent()

        assertEquals(listOf("Plex", "Termux"), labelsOf(vm))
    }

    @Test
    fun resumeRefreshesContinueWatching() = runTest {
        val vm = viewModel()

        vm.onResume()
        runCurrent()

        assertEquals(1, plexRefreshes)
    }

    @Test
    fun remotePlexLaunchRefreshesTheOpenShelfAndPicksUpDelayedProgress() = runTest {
        val ages = mutableListOf<Long>()
        refreshContinue = { age ->
            ages += age
            if (ages.size == 2) continueItems.emit(listOf(plexItem("9")))
        }
        stats.value += LaunchStat("owner", "plex:9", 10, 1)
        val vm = subscribed(viewModel())
        stats.value = stats.value.map { if (it.itemKey == "plex:9") it.copy(lastLaunchedAt = 100) else it }
        runCurrent()
        advanceTimeBy(1_001)
        assertEquals(listOf(0L), ages)
        assertEquals(listOf("Plex", "Termux"), labelsOf(vm))
        advanceTimeBy(CONTINUE_MAX_AGE_MS)
        runCurrent()
        assertEquals(listOf(0L, CONTINUE_MAX_AGE_MS), ages)
        assertEquals(listOf("m9", "Plex", "Termux"), labelsOf(vm))
        assertEquals(0, plexRefreshes)
    }

    @Test
    fun remoteAppAndTitleLaunchesInOneSyncTriggerOneRequest() = runTest {
        val ages = mutableListOf<Long>()
        refreshContinue = { ages += it }
        subscribed(viewModel())
        stats.value += LaunchStat("owner", "plex:10", 100, 0)
        runCurrent()
        advanceTimeBy(500)
        stats.value = stats.value.map { if (it.itemKey == plex.itemKey) it.copy(lastLaunchedAt = 200) else it }
        runCurrent()
        advanceTimeBy(501)
        assertTrue(ages.isEmpty())
        advanceTimeBy(500)
        assertEquals(listOf(0L), ages)
    }

    @Test
    fun initialHistoryLocalPlayAndUnrelatedSyncDoNotRefetchPlex() = runTest {
        val ages = mutableListOf<Long>()
        refreshContinue = { ages += it }
        stats.value += LaunchStat("owner", "plex:9", 10, 0)
        subscribed(viewModel())
        stats.value = stats.value.map { if (it.itemKey == "plex:9") it.copy(lastLaunchedAt = 100, launchCount = 1) else it }
        runCurrent()
        stats.value += LaunchStat("owner", "app:other", 200, 0)
        runCurrent()
        advanceTimeBy(2_000)
        assertTrue(ages.isEmpty())
    }

    @Test
    fun resumeAfterHandoffForcesRefreshOnce() = runTest {
        val vm = viewModel()
        handoffPending = true

        vm.onResume()
        runCurrent()
        vm.onResume()
        runCurrent()

        assertEquals(2, plexRefreshes)
        assertEquals(1, forcedRefreshes)
    }

    @Test
    fun finishedItemLeavesShelf() = runTest {
        val vm = subscribed(viewModel())
        continueItems.tryEmit(listOf(plexItem("9").copy(lastViewedAt = 5_000)))
        runCurrent()
        assertEquals(listOf("m9", "Plex", "Termux"), labelsOf(vm))

        continueItems.tryEmit(emptyList())
        runCurrent()

        assertEquals(listOf("Plex", "Termux"), labelsOf(vm))
    }

    private fun resumeCard() = ResumeCard(
        id = "offer", title = "The episode", app = plex.label, room = "Bedroom",
        action = "Open in Plex", detail = "Bedroom will keep playing",
        positionMs = 15_000, durationMs = 60_000, live = true,
        packageName = plex.packageName, itemKey = "plex:9", viewer = "owner", playing = true,
    )

    @Test
    fun handoffReplacesDuplicateAndDeliversTheSelectedOffer() = runTest {
        val vm = subscribed(viewModel())
        continueItems.tryEmit(listOf(plexItem("9").copy(lastViewedAt = 5_000)))
        runCurrent()
        val state = vm.state.value
        val offer = resumeCard()
        val items = checkNotNull(state.shelf).withResumeCard(offer, "owner", state.visibleApps)
        assertEquals(listOf("plex:9", plex.itemKey, termux.itemKey), items.map { it.itemKey })
        val entry = items.first() as ResumeShelfEntry
        assertEquals(plex, entry.app)
        assertEquals("Playing in Bedroom", entry.location)
        assertEquals(0.25f, entry.progress)
        assertEquals("Plex · Bedroom will keep playing", vm.statLine(entry, Instant.EPOCH))
        var selected: ResumeCard? = null
        vm.open(entry, resumeHere = { selected = it })
        assertEquals(offer, selected)
        assertEquals(0, launched)
        assertEquals(emptyList<Page>(), openedPages)
    }

    @Test
    fun builtInResumeNeedsNeitherAnInstalledPlexAppNorACachedTitle() = runTest {
        apps.value = listOf(termux)
        val vm = subscribed(viewModel())
        val offer = resumeCard().copy(app = "Overwatch", action = "Resume here", packageName = BUILT_IN_PLEX)
        val state = vm.state.value
        val shelf = checkNotNull(state.shelf)
        assertEquals(shelf, shelf.withResumeCard(offer, "another", state.visibleApps))
        val entry = shelf.withResumeCard(offer, "owner", state.visibleApps).first() as ResumeShelfEntry
        assertNull(entry.app)
        assertNull(entry.matched)
        assertEquals("Playing in Bedroom", entry.location)
        var selected: ResumeCard? = null
        vm.open(entry, resumeHere = { selected = it })
        assertEquals(offer, selected)

        continueItems.tryEmit(listOf(plexItem("9").copy(lastViewedAt = 5_000)))
        runCurrent()
        val updated = checkNotNull(vm.state.value.shelf).withResumeCard(offer.copy(live = false), "owner", state.visibleApps)
        assertEquals(listOf("plex:9", termux.itemKey), updated.map { it.itemKey })
        val bookmark = updated.first() as ResumeShelfEntry
        assertTrue(bookmark.matched is MediaShelfEntry)
        assertEquals("Last watched in Bedroom", bookmark.location)
    }

    @Test
    fun staleProfileHiddenOrUninstalledAppSuppressesResume() = runTest {
        val vm = subscribed(viewModel())
        val offer = resumeCard()
        fun items(viewer: String?) = vm.state.value.run { checkNotNull(shelf).withResumeCard(offer, viewer, visibleApps) }
        assertEquals(vm.state.value.shelf, items(null))
        assertEquals(vm.state.value.shelf, items("another"))
        prefs.value = listOf(AppPref("owner", plex.packageName, false, true, 0))
        runCurrent()
        assertEquals(vm.state.value.shelf, items("owner"))
        apps.value = listOf(termux)
        prefs.value = emptyList()
        runCurrent()
        assertEquals(vm.state.value.shelf, items("owner"))
    }

    @Test
    fun lateHandoffKeepsTheFocusedAppEvenAtTheShelfLimit() = runTest {
        apps.value = List(22) { termux.copy(packageName = "pkg.$it", label = "App $it") } + plex
        stats.value = apps.value.orEmpty().mapIndexed { index, app -> LaunchStat("owner", app.itemKey, index + 1L, 1) }
        val vm = subscribed(viewModel())
        val state = vm.state.value
        val before = checkNotNull(state.shelf)
        val key = before.last().itemKey
        val after = before.withResumeCard(resumeCard().copy(live = false), "owner", state.visibleApps)
        assertEquals(20, before.size)
        assertEquals(21, after.size)
        assertEquals(20, resolveSelectedIndex(after, key, 19))
        assertEquals("Last watched in Bedroom", (after.first() as ResumeShelfEntry).location)
    }

    @Test
    fun removalBackfillsTheShelfWithoutRemovingAppsFromTheLibrary() = runTest {
        val installed = List(21) { termux.copy(packageName = "pkg.$it") }
        apps.value = installed
        stats.value = installed.mapIndexed { index, app -> LaunchStat("owner", app.itemKey, 100L - index, 1) }
        val vm = subscribed(viewModel())
        assertEquals(20, vm.state.value.shelf?.size)
        preferences.value = RecentPreferences(dismissed = mapOf(installed.first().itemKey to 100L))
        runCurrent()
        assertEquals(installed.drop(1).map { it.itemKey }, vm.state.value.shelf?.map { it.itemKey })
        assertEquals(21, vm.state.value.visibleApps.size)
    }

    @Test
    fun openMediaPushesDetails() = runTest {
        val vm = subscribed(viewModel())
        var started = 0

        vm.open(MediaShelfEntry(plexItem("9"), lastUsedAt = 1, tag = null)) { started++ }
        runCurrent()

        assertEquals(listOf<Page>(Page.Details("9")), openedPages)
        assertEquals(0, launched)
        assertEquals(0, started)
    }

    @Test
    fun openShowPushesTheShowPageWithItsSeasons() = runTest {
        val vm = subscribed(viewModel())
        vm.open(MediaShelfEntry(plexItem("8", kind = PlexKind.SHOW), lastUsedAt = 1, tag = null))
        runCurrent()
        assertEquals(listOf<Page>(Page.Show("8")), openedPages)
    }

    @Test
    fun unfinishedMovieResumesUnlessDetailsFirstIsSelected() = runTest {
        val vm = subscribed(viewModel())
        val movie = plexItem("42", viewOffsetMs = 12_000L)
        val recent = MediaShelfEntry(movie, 1, null)
        var started = 0
        vm.open(recent) { started++ }
        runCurrent()
        assertEquals(listOf(movie), plexStarts)
        assertEquals(1, started)
        assertEquals(emptyList<Page>(), openedPages)

        preferences.value = RecentPreferences(resumePlex = false)
        runCurrent()
        vm.open(recent) { started++ }
        runCurrent()
        assertEquals(listOf(movie), plexStarts)
        assertEquals(listOf(Page.Details("42")), openedPages)
        assertEquals(1, started)
    }

    @Test
    fun unavailableResumeFallsBackToTheSameTitle() = runTest {
        canStartPlex = false
        val vm = subscribed(viewModel())
        vm.open(MediaShelfEntry(plexItem("17", viewOffsetMs = 2_000), 1, null)) { error("Did not start") }
        runCurrent()
        assertEquals(listOf(Page.Details("17")), openedPages)
    }

    @Test
    fun mediaStatLineShowsRemainingTime() {
        val item = plexItem("9", viewOffsetMs = 40 * 60_000L).copy(durationMs = 112 * 60_000L)
        assertEquals("1 HR 12 MIN LEFT", viewModel().statLine(MediaShelfEntry(item, 1, null), Instant.EPOCH))
    }

    @Test
    fun shelfIncludesGames() = runTest {
        gameList.value = listOf(steamEntry(620, name = "Portal 2", lastPlayedAt = 5_000))
        val vm = subscribed(viewModel())
        assertEquals(listOf("g620", "Plex", "Termux"), labelsOf(vm))
    }

    @Test
    fun nullGamesDoNotBlockShelf() = runTest {
        gameList.value = null
        val vm = subscribed(viewModel())
        assertEquals(listOf("Plex", "Termux"), labelsOf(vm))
    }

    @Test
    fun openGamePushesGamePage() = runTest {
        val vm = subscribed(viewModel())
        var started = 0
        vm.open(GameShelfEntry(steamEntry(620), lastUsedAt = 1)) { started++ }
        runCurrent()
        assertEquals(listOf<Page>(Page.Game("steam:620")), openedPages)
        assertEquals(0, launched)
        assertEquals(0, started)
    }

    @Test
    fun resumeRefreshesSteamFifteenMinutes() = runTest {
        viewModel().onResume()
        runCurrent()
        assertEquals(listOf(false), steamRefreshes)
    }

    @Test
    fun resumeAfterLaunchForcesRefresh() = runTest {
        gameLaunchPending = true
        val vm = viewModel()
        vm.onResume()
        runCurrent()
        vm.onResume()
        runCurrent()
        assertEquals(listOf(true, false), steamRefreshes)
    }

    @Test
    fun gameStatLineUsesTwoWeeks() {
        val entry = GameShelfEntry(steamEntry(620, twoWeeksMin = 216), lastUsedAt = 1)
        assertEquals("LAST TWO WEEKS: 3.6 HRS", viewModel().statLine(entry, Instant.EPOCH))
    }

    private fun TestScope.shelvesSeen(vm: HomeViewModel): List<List<String>> {
        val seen = mutableListOf<List<String>>()
        continueItems.tryEmit(emptyList())
        backgroundScope.launch(Dispatchers.Main) {
            vm.state.collect { state -> labelsOf(vm)?.let { if (state.shelf != null) seen += it } }
        }
        return seen
    }

    private val portal get() = steamEntry(620, name = "Portal 2", lastPlayedAt = 5_000)

    @Test
    fun firstShelfAlreadyHasGamesArrivingShortlyAfterStart() = runTest {
        gamesFlow = kotlinx.coroutines.flow.flow { delay(100); emit(listOf(portal)) }
        val seen = shelvesSeen(viewModel())
        runCurrent()
        assertEquals(emptyList<List<String>>(), seen)

        advanceTimeBy(150)
        runCurrent()

        assertEquals(listOf("g620", "Plex", "Termux"), seen.first())

        advanceTimeBy(1_000)
        runCurrent()

        assertEquals(listOf("g620", "Plex", "Termux"), seen.last())
    }

    @Test
    fun silentGamesFlowDoesNotHoldBackShelf() = runTest {
        gamesFlow = kotlinx.coroutines.flow.flow { kotlinx.coroutines.awaitCancellation() }
        val vm = subscribed(viewModel())
        assertNull(vm.state.value.shelf)

        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(listOf("Plex", "Termux"), labelsOf(vm))
    }

    @Test
    fun throwingGamesFlowDoesNotHoldBackShelf() = runTest {
        gamesFlow = kotlinx.coroutines.flow.flow { error("room is gone") }
        val vm = subscribed(viewModel())
        assertEquals(listOf("Plex", "Termux"), labelsOf(vm))
    }

    @Test
    fun gamesArrivingAfterTheWaitStillJoinTheShelf() = runTest {
        gamesFlow = kotlinx.coroutines.flow.flow { delay(5_000); emit(listOf(portal)) }
        val vm = subscribed(viewModel())
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(listOf("Plex", "Termux"), labelsOf(vm))

        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(listOf("g620", "Plex", "Termux"), labelsOf(vm))
    }

    private val upload = YouTubeVideo("v0000000001", ChannelId("UC0000000000000000000001"), "Test Channel One", "First", 900L)

    @Test
    fun pairedVideoWithoutLocalMetadataResumesUntilHiddenOrRemoved() = runTest {
        apps.value = listOf(youtube)
        stats.value = listOf(LaunchStat("owner", youtube.itemKey, 500, 1))
        val vm = subscribed(viewModel())
        val remote = RecentVideo(upload.videoId, "From another TV", 800, positionMs = 12_000, durationMs = 60_000)
        paired.value = listOf(remote)
        runCurrent()
        val card = vm.state.value.shelf!!.single() as VideoShelfEntry
        assertEquals("From another TV", card.video.title)
        assertEquals(VideoShelfEntry.Source.PAIRED, card.source)
        vm.open(card)
        runCurrent()
        assertEquals(listOf(upload.videoId to 12_000L), resumed)
        prefs.value = listOf(AppPref("owner", youtube.packageName, false, true, 0))
        runCurrent()
        assertTrue(labelsOf(vm)!!.isEmpty())
        vm.open(card)
        runCurrent()
        prefs.value = emptyList()
        paired.value = emptyList()
        runCurrent()
        assertEquals(listOf("YouTube"), labelsOf(vm))
        vm.open(card)
        runCurrent()
        assertEquals(1, resumed.size)
        assertTrue(played.isEmpty())
    }

    @Test
    fun recentUsesNewestProgressAndFinishedPlaybackDoesNotResumeAnOlderPosition() = runTest {
        videoList.value = listOf(upload)
        val vm = subscribed(viewModel())
        val remote = RecentVideo(upload.videoId, "Remote", 800, positionMs = 15_000, durationMs = 60_000)
        paired.value = listOf(remote)
        history.value = HistoryState(true, listOf(HistoryEntry(upload, 20_000, 60_000, 900)))
        runCurrent()
        val card = vm.state.value.shelf!!.filterIsInstance<VideoShelfEntry>().single()
        assertEquals(upload, card.video)
        vm.open(card)
        runCurrent()
        paired.value = listOf(remote.copy(at = 950))
        runCurrent()
        vm.open(card)
        runCurrent()
        paired.value = listOf(remote.copy(at = 990, positionMs = 59_000))
        runCurrent()
        vm.open(card)
        runCurrent()
        assertEquals(listOf(upload.videoId to 20_000L, upload.videoId to 15_000L), resumed)
        assertEquals(listOf(upload.videoId), played)
    }

    @Test
    fun watchingReplacesTheAppInRecentAndClearingHistoryRestoresIt() = runTest {
        apps.value = listOf(youtube, termux)
        stats.value = listOf(LaunchStat("owner", youtube.itemKey, 500, 1))
        val vm = subscribed(viewModel())
        backgroundScope.launch(Dispatchers.Main) { vm.appsRow.collect {} }
        val saved = HistoryEntry(upload.copy(publishedAt = 0), 12_000, 60_000, 800)
        history.value = HistoryState(enabled = true, entries = listOf(saved))
        runCurrent()
        assertEquals(listOf("vv0000000001"), labelsOf(vm))
        assertEquals(listOf(youtube, termux), vm.state.value.visibleApps.map { it.app })
        assertEquals(listOf(youtube, termux), vm.appsRow.value)
        val card = vm.state.value.shelf!!.first() as VideoShelfEntry
        var started = 0
        vm.open(card) { started++ }
        runCurrent()
        assertEquals(listOf(upload.videoId to 12_000L), resumed)
        assertEquals(1, started)

        history.value = HistoryState(enabled = true, generation = 1)
        vm.open(card)
        runCurrent()
        assertEquals(listOf("YouTube"), labelsOf(vm))
        assertEquals(1, resumed.size)
        assertEquals(emptyList<String>(), played)
    }

    @Test
    fun recentUploadReadsCurrentProgressButNeverResumesCompletedOrDisabledHistory() = runTest {
        videoList.value = listOf(upload)
        val vm = subscribed(viewModel())
        val saved = HistoryEntry(upload, 12_000, 60_000, 950)
        history.value = HistoryState(true, listOf(saved))
        runCurrent()
        val card = vm.state.value.shelf!!.filterIsInstance<VideoShelfEntry>().single()
        vm.open(card)
        runCurrent()
        history.value = HistoryState(true, listOf(saved.copy(positionMs = 59_000)))
        vm.open(card)
        runCurrent()
        history.value = HistoryState()
        vm.open(card)
        runCurrent()
        assertEquals(listOf(upload.videoId to 12_000L), resumed)
        assertEquals(listOf(upload.videoId, upload.videoId), played)
        assertTrue(vm.state.value.shelf!!.none { it is VideoShelfEntry })
    }

    @Test
    fun launchedSubscriptionPreviewPlaysFromRecentUntilRemovedByTheApp() = runTest {
        stats.value += LaunchStat("owner", upload.itemKey, 700, 1)
        val vm = subscribed(viewModel())
        vm.showRecommendations()
        runCurrent()
        assertEquals(listOf("Plex", "Termux"), labelsOf(vm))

        previews.value = YouTubeRecommendations(subscriptions = listOf(upload.copy(publishedAt = 0)))
        runCurrent()
        val card = vm.state.value.shelf!!.filterIsInstance<VideoShelfEntry>().single()
        assertEquals(VideoShelfEntry.Source.PREVIEW, card.source)
        vm.open(card)
        runCurrent()
        assertEquals(listOf(upload.videoId), played)

        previews.value = YouTubeRecommendations()
        runCurrent()
        assertEquals(listOf("Plex", "Termux"), labelsOf(vm))
        vm.open(card)
        runCurrent()
        assertEquals(listOf(upload.videoId), played)
        vm.hideRecommendations()
    }

    @Test
    fun launchedPreviewRespectsAppRecencyPinsVisibilityAndListingsAccess() = runTest {
        stats.value = emptyList()
        apps.value = listOf(youtube, termux)
        previews.value = YouTubeRecommendations(listOf(upload.copy(publishedAt = 0)))
        val vm = subscribed(viewModel())
        vm.showRecommendations()
        runCurrent()
        assertEquals(emptyList<String>(), labelsOf(vm))
        stats.value = listOf(LaunchStat("owner", upload.itemKey, 700, 1))
        runCurrent()
        assertEquals(listOf("vv0000000001"), labelsOf(vm))
        val preview = vm.state.value.shelf!!.first()
        stats.value = stats.value + LaunchStat("owner", youtube.itemKey, 800, 1)
        runCurrent()
        assertEquals(listOf("YouTube", "vv0000000001"), labelsOf(vm))

        stats.value = stats.value.take(1)
        prefs.value = listOf(AppPref("owner", youtube.packageName, pinned = true, hidden = false, pinOrder = 0))
        runCurrent()
        assertEquals(listOf("YouTube", "vv0000000001"), labelsOf(vm))
        prefs.value = listOf(AppPref("owner", youtube.packageName, pinned = false, hidden = true, pinOrder = 0))
        runCurrent()
        assertEquals(emptyList<String>(), labelsOf(vm))
        assertEquals(listOf(termux), vm.state.value.visibleApps.map { it.app })

        prefs.value = emptyList()
        vm.hideRecommendations()
        vm.open(preview)
        runCurrent()
        assertEquals(emptyList<String>(), labelsOf(vm))
        assertEquals(emptyList<String>(), played)
    }

    @Test
    fun shelfIncludesUploadsOnlyAfterActivity() = runTest {
        videoList.value = listOf(upload)
        val vm = subscribed(viewModel())
        assertEquals(listOf("Plex", "Termux"), labelsOf(vm))
        stats.value += LaunchStat("owner", upload.itemKey, 950, 1)
        runCurrent()
        assertEquals(listOf("vv0000000001", "Plex", "Termux"), labelsOf(vm))
    }

    @Test
    fun openVideoPlaysIt() = runTest {
        val vm = subscribed(viewModel())
        vm.open(VideoShelfEntry(upload, lastUsedAt = 1))
        runCurrent()
        assertEquals(listOf("v0000000001"), played)
        assertEquals(emptyList<Page>(), openedPages)
        assertEquals(0, launched)
    }

    @Test
    fun videoNotInstalledMessage() = runTest {
        videoLaunch = VideoLaunch.NotInstalled
        val vm = subscribed(viewModel())
        var started = 0
        vm.open(VideoShelfEntry(upload, lastUsedAt = 1)) { started++ }
        runCurrent()
        assertEquals("YouTube isn't installed on this TV.", vm.state.value.message)
        assertEquals(0, started)
    }

    @Test
    fun videoStartRunsOnStarted() = runTest {
        val vm = subscribed(viewModel())
        val entry = VideoShelfEntry(upload, lastUsedAt = 1)
        var started = 0

        videoLaunch = VideoLaunch.NotInstalled
        vm.open(entry) { started++ }
        runCurrent()
        assertEquals(0, started)

        videoLaunch = VideoLaunch.Started
        vm.open(entry) { started++ }
        runCurrent()
        assertEquals(1, started)
    }

    @Test
    fun resumeRefreshesYouTube() = runTest {
        viewModel().onResume()
        runCurrent()
        assertEquals(listOf("youtube"), youtubeRefreshes)
    }

    @Test
    fun youtubeRefreshFailureIsContained() = runTest {
        youtubeRefreshFails = true
        viewModel().onResume()
        runCurrent()
        assertEquals(1, plexRefreshes)
        assertEquals(listOf(false), steamRefreshes)
        assertEquals(1, youtubeRefreshes.size)
    }

    @Test
    fun videoStatLineUsesUploadAge() {
        val now = Instant.ofEpochMilli(900L).plus(Duration.ofHours(3))
        val entry = VideoShelfEntry(upload, lastUsedAt = now.toEpochMilli())
        assertEquals("TEST CHANNEL ONE · 3 HRS AGO", viewModel().statLine(entry, now))
    }

    @Test
    fun firstShelfAlreadyHasVideosArrivingShortlyAfterStart() = runTest {
        stats.value += LaunchStat("owner", upload.itemKey, 950, 1)
        videosFlow = kotlinx.coroutines.flow.flow { delay(100); emit(listOf(upload)) }
        val seen = shelvesSeen(viewModel())
        runCurrent()
        assertEquals(emptyList<List<String>>(), seen)

        advanceTimeBy(150)
        runCurrent()

        assertEquals(listOf("vv0000000001", "Plex", "Termux"), seen.first())

        advanceTimeBy(1_000)
        runCurrent()

        assertEquals(listOf("vv0000000001", "Plex", "Termux"), seen.last())
    }

    @Test
    fun silentVideosFlowDoesNotHoldBackShelf() = runTest {
        videosFlow = kotlinx.coroutines.flow.flow { kotlinx.coroutines.awaitCancellation() }
        val vm = subscribed(viewModel())
        assertNull(vm.state.value.shelf)

        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(listOf("Plex", "Termux"), labelsOf(vm))
    }

    @Test
    fun throwingVideosFlowDoesNotHoldBackShelf() = runTest {
        videosFlow = kotlinx.coroutines.flow.flow { error("room is gone") }
        val vm = subscribed(viewModel())
        assertEquals(listOf("Plex", "Termux"), labelsOf(vm))
    }

    @Test
    fun videosArrivingAfterTheWaitStillJoinTheShelf() = runTest {
        stats.value += LaunchStat("owner", upload.itemKey, 950, 1)
        videosFlow = kotlinx.coroutines.flow.flow { delay(5_000); emit(listOf(upload)) }
        val vm = subscribed(viewModel())
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(listOf("Plex", "Termux"), labelsOf(vm))

        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(listOf("vv0000000001", "Plex", "Termux"), labelsOf(vm))
    }

    @Test
    fun gamesAndVideosShareOneWait() = runTest {
        gamesFlow = kotlinx.coroutines.flow.flow { kotlinx.coroutines.awaitCancellation() }
        videosFlow = kotlinx.coroutines.flow.flow { kotlinx.coroutines.awaitCancellation() }
        val vm = subscribed(viewModel())

        advanceTimeBy(FIRST_EMISSION_WAIT_MS + 50)
        runCurrent()

        assertEquals(listOf("Plex", "Termux"), labelsOf(vm))
    }

    @Test
    fun throwingVideoStartShowsOpenFailedMessage() = runTest {
        videoThrows = true
        val vm = subscribed(viewModel())
        var started = 0
        vm.open(VideoShelfEntry(upload, lastUsedAt = 1)) { started++ }
        runCurrent()
        assertEquals("Couldn't open this video.", vm.state.value.message)
        assertEquals(0, started)
    }
}
