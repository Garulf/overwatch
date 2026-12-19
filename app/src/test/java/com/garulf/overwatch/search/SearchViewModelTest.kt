package com.garulf.overwatch.search

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.steamEntry
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexLibrary
import com.garulf.overwatch.plex.ui.FakePlexLibrary
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.plex.play.plexItem
import com.garulf.overwatch.shell.Overlay
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.play.VideoLaunch
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.shell.ShellState
import com.garulf.overwatch.shell.reduce
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import com.garulf.overwatch.plex.PlexItem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    private val movie = plexItem(ratingKey = "10", kind = PlexKind.MOVIE, title = "Matrix")
    private val show = plexItem(ratingKey = "20", kind = PlexKind.SHOW, title = "Mad Men")
    private val maps = LaunchableApp("pkg.maps", "Main", "Maps", true)
    private val opened = mutableListOf<Page>()
    private val played = mutableListOf<String>()
    private val mapVideo = YouTubeVideo("v0000000001", ChannelId("UC0000000000000000000001"), "Test Channel One", "Map Tour", 1L)

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(
        movies: List<PlexItem>? = listOf(movie),
        shows: List<PlexItem>? = listOf(show),
        games: Flow<List<GameEntry>?> = MutableStateFlow(emptyList()),
        videos: Flow<List<YouTubeVideo>?> = MutableStateFlow(emptyList()),
        videoLaunch: VideoLaunch = VideoLaunch.Started,
        videoThrows: Boolean = false,
        episodes: Flow<List<PlexItem>?> = flowOf(emptyList()),
        appPrefs: Flow<List<AppPref>> = flowOf(emptyList()),
        launchStats: Flow<List<LaunchStat>> = flowOf(emptyList()),
    ): SearchViewModel {
        val viewModel = SearchViewModel(
            apps = MutableStateFlow(listOf(maps)),
            movies = MutableStateFlow(movies),
            shows = MutableStateFlow(shows),
            games = games,
            episodes = episodes,
            appPrefs = appPrefs,
            launchStats = launchStats,
            videos = videos,
            playVideo = { played += it.videoId; if (videoThrows) error("intent failed"); videoLaunch },
            launchApp = { error("not launched") },
            openPage = { opened += it },
            rankDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.results.collect {} }
        return viewModel
    }

    @Test
    fun openingShowPushesShowPage() = runTest {
        val viewModel = viewModel()
        viewModel.setQuery("mad")
        advanceUntilIdle()
        viewModel.open(viewModel.results.value.single() as SearchResult.Media)
        assertEquals(listOf<Page>(Page.Show("20")), opened)
    }

    @Test
    fun openingMovieClosesSearchAndPushesDetails() = runTest {
        val viewModel = viewModel()
        viewModel.setQuery("matrix")
        advanceUntilIdle()
        viewModel.open(viewModel.results.value.single() as SearchResult.Media)
        assertEquals(listOf<Page>(Page.Details("10")), opened)
        val state = reduce(ShellState(overlay = Overlay.Search), ShellEvent.OpenPage(opened.single()))
        assertEquals(null, state.overlay)
        assertEquals(opened, state.pages)
    }

    @Test
    fun cachedEpisodesOpenTheirOwnDetailsAndOnlyAppearOnce() = runTest {
        val profile = ProfileId("kid")
        val episode = plexItem("31", PlexKind.EPISODE, "The Wheel", grandparentRatingKey = "20")
        val library = object : PlexLibrary by FakePlexLibrary() {
            override fun continueWatching(profile: ProfileId) = flowOf(listOf(episode))
            override fun recent(profile: ProfileId) = flowOf(listOf(movie, episode.copy(ratingKey = "32"), episode))
            override fun recentlyPlayed(kind: PlexKind, profile: ProfileId): Flow<List<PlexItem>?> {
                assertEquals(PlexKind.SHOW, kind)
                assertEquals("kid", profile.value)
                return flowOf(listOf(episode.copy(ratingKey = "33")))
            }
        }
        val viewModel = viewModel(episodes = searchEpisodes(library, profile))
        viewModel.setQuery("wheel")
        advanceUntilIdle()
        assertEquals(listOf("plex:31", "plex:32", "plex:33"), viewModel.results.value.map { it.key })
        viewModel.open(viewModel.results.value.first() as SearchResult.Media)
        assertEquals(listOf<Page>(Page.Details("31")), opened)
    }

    @Test
    fun hiddenAppsStayOutEvenWithRecentLaunchesAndReappearWhenUnhidden() = runTest {
        val prefs = MutableStateFlow(listOf(AppPref("kid", maps.packageName, pinned = false, hidden = true, pinOrder = 0)))
        val stats = MutableStateFlow(listOf(LaunchStat("kid", maps.itemKey, 100L, 20)))
        val viewModel = viewModel(appPrefs = prefs, launchStats = stats)
        viewModel.setQuery("ma")
        advanceUntilIdle()
        assertEquals(listOf("plex:20", "plex:10"), viewModel.results.value.map { it.key })
        prefs.value = emptyList()
        advanceUntilIdle()
        assertEquals(maps.itemKey, viewModel.results.value.first().key)
        stats.value = emptyList()
        advanceUntilIdle()
        assertEquals("plex:20", viewModel.results.value.first().key)
    }

    @Test
    fun anUnavailableEpisodeCacheDoesNotBlockOtherLibraries() = runTest {
        val viewModel = viewModel(episodes = flow { awaitCancellation() })
        viewModel.setQuery("ma")
        advanceUntilIdle()
        assertEquals(3, viewModel.results.value.size)
    }

    @Test
    fun noPlexWhenSignedOut() = runTest {
        val viewModel = viewModel(movies = null, shows = null)
        viewModel.setQuery("ma")
        advanceUntilIdle()
        assertEquals(listOf<SearchResult>(SearchResult.App(maps)), viewModel.results.value)
    }

    @Test
    fun appsAndPlexShareResults() = runTest {
        val viewModel = viewModel()
        viewModel.setQuery("ma")
        advanceUntilIdle()
        assertEquals(
            listOf<SearchResult>(SearchResult.Media(show), SearchResult.App(maps), SearchResult.Media(movie)),
            viewModel.results.value,
        )
    }

    @Test
    fun openingGamePushesGamePage() = runTest {
        val viewModel = viewModel(games = MutableStateFlow(listOf(steamEntry(620, name = "Portal 2"))))
        viewModel.setQuery("portal")
        advanceUntilIdle()
        viewModel.open(viewModel.results.value.single() as SearchResult.Game)
        assertEquals(listOf<Page>(Page.Game("steam:620")), opened)
    }

    @Test
    fun missingGamesDoNotHideOtherResults() = runTest {
        val viewModel = viewModel(games = MutableStateFlow(null))
        viewModel.setQuery("mad")
        advanceUntilIdle()
        assertEquals(1, viewModel.results.value.size)
    }

    @Test
    fun throwingGamesFlowKeepsAppAndPlexResults() = runTest {
        val viewModel = viewModel(games = flow { error("room is gone") })
        viewModel.setQuery("ma")
        advanceUntilIdle()
        assertEquals(listOf("plex:20", "app:pkg.maps", "plex:10"), viewModel.results.value.map { it.key })
    }

    @Test
    fun silentGamesFlowDoesNotHoldBackResults() = runTest {
        val viewModel = viewModel(games = flow { awaitCancellation() })
        viewModel.setQuery("ma")
        advanceUntilIdle()
        assertEquals(3, viewModel.results.value.size)
    }

    @Test
    fun openingVideoPlaysIt() = runTest {
        val viewModel = viewModel(videos = MutableStateFlow(listOf(mapVideo)))
        viewModel.setQuery("tour")
        advanceUntilIdle()
        viewModel.play(viewModel.results.value.single() as SearchResult.Video)
        advanceUntilIdle()
        assertEquals(listOf("v0000000001"), played)
        assertEquals(emptyList<Page>(), opened)
    }

    @Test
    fun videoNotInstalledShowsMessage() = runTest {
        val viewModel = viewModel(videos = MutableStateFlow(listOf(mapVideo)), videoLaunch = VideoLaunch.NotInstalled)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.message.collect {} }
        viewModel.setQuery("tour")
        advanceUntilIdle()
        viewModel.play(viewModel.results.value.single() as SearchResult.Video)
        runCurrent()
        assertEquals("YouTube isn't installed on this TV.", viewModel.message.value)
    }

    @Test
    fun throwingVideosFlowKeepsOtherResults() = runTest {
        val viewModel = viewModel(videos = flow { error("room is gone") })
        viewModel.setQuery("ma")
        advanceUntilIdle()
        assertEquals(listOf("plex:20", "app:pkg.maps", "plex:10"), viewModel.results.value.map { it.key })
    }

    @Test
    fun silentVideosFlowDoesNotHoldBackResults() = runTest {
        val viewModel = viewModel(videos = flow { awaitCancellation() })
        viewModel.setQuery("ma")
        advanceUntilIdle()
        assertEquals(3, viewModel.results.value.size)
    }

    @Test
    fun throwingVideoStartShowsOpenFailedMessage() = runTest {
        val viewModel = viewModel(videos = MutableStateFlow(listOf(mapVideo)), videoThrows = true)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.message.collect {} }
        viewModel.setQuery("tour")
        advanceUntilIdle()
        viewModel.play(viewModel.results.value.single() as SearchResult.Video)
        runCurrent()
        assertEquals("Couldn't open this video.", viewModel.message.value)
    }
}
