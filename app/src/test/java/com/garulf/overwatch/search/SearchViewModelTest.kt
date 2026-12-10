package com.garulf.overwatch.search

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.steamEntry
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.plexItem
import com.garulf.overwatch.shell.Overlay
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.shell.ShellState
import com.garulf.overwatch.shell.reduce
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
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
    ): SearchViewModel {
        val viewModel = SearchViewModel(
            apps = MutableStateFlow(listOf(maps)),
            movies = MutableStateFlow(movies),
            shows = MutableStateFlow(shows),
            games = games,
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
}
