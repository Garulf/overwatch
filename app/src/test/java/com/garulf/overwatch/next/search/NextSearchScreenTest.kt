package com.garulf.overwatch.next.search

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.ui.nextCardTag
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.plexItem
import com.garulf.overwatch.plex.ui.useRemoteInput
import com.garulf.overwatch.screenshots.FakeArtBook
import com.garulf.overwatch.screenshots.fakeImageLoader
import com.garulf.overwatch.search.EMPTY_SEARCH_TITLE
import com.garulf.overwatch.search.NO_RESULTS
import com.garulf.overwatch.search.SearchResult
import com.garulf.overwatch.search.SearchViewModel
import com.garulf.overwatch.search.key
import com.garulf.overwatch.search.kind
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextSearchScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val app = LaunchableApp("pkg.moon", "Main", "Moon Reader", isLeanback = true)
    private val movie = plexItem(ratingKey = "10", kind = PlexKind.MOVIE, title = "Moon")
    private val sequel = plexItem(ratingKey = "11", kind = PlexKind.MOVIE, title = "Moonrise")
    private val movies = MutableStateFlow(listOf(movie, sequel))
    private val opened = mutableListOf<Page>()
    private var shown by mutableStateOf(true)
    private val viewModel = SearchViewModel(
        apps = MutableStateFlow(listOf(app)),
        movies = movies,
        shows = MutableStateFlow(emptyList()),
        games = MutableStateFlow(emptyList()),
        launchApp = { LaunchResult.Started },
        openPage = opened::add,
        rankDispatcher = Dispatchers.Unconfined,
    )

    @Before
    fun remote() = compose.activity.useRemoteInput()

    @After
    fun tearDown() = compose.runOnUiThread { viewModel.viewModelScope.cancel() }

    @Test
    fun anEmptySearchKeepsTheFieldFocused() {
        search("")
        field().assertIsFocused()
        compose.onNodeWithText(EMPTY_SEARCH_TITLE).assertExists()
        press(Key.DirectionDown)
        field().assertIsFocused()
    }

    @Test
    fun aQueryWithNoMatchesSaysSo() {
        search("zzz")
        compose.onNodeWithText(NO_RESULTS).assertExists()
        field().assertIsFocused()
    }

    @Test
    fun downWalksTheRowsAndUpReturnsToTheField() {
        search("moon")
        press(Key.DirectionDown)
        result(movie()).assertIsFocused()
        press(Key.DirectionRight)
        result(sequel()).assertIsFocused()
        press(Key.DirectionDown)
        result(SearchResult.App(app)).assertIsFocused()
        press(Key.DirectionUp)
        result(sequel()).assertIsFocused()
        press(Key.DirectionUp)
        field().assertIsFocused()
    }

    @Test
    fun comingBackFromATitleReturnsToItsCard() {
        search("moon")
        result(sequel()).requestFocus()
        press(Key.DirectionCenter)
        assertEquals(1, opened.size)
        shown = false
        settle()
        shown = true
        settle()
        field().assertTextContains("moon")
        result(sequel()).assertIsFocused()
    }

    @Test
    fun aResultThatDisappearsHandsFocusOn() {
        search("moon")
        result(sequel()).requestFocus()
        settle()
        movies.value = listOf(movie)
        settle()
        result(movie()).assertIsFocused()
    }

    @Test
    fun clearingTheSearchReturnsToAnEmptyField() {
        search("moon")
        compose.onNodeWithContentDescription(CLEAR_SEARCH).requestFocus()
        press(Key.DirectionCenter)
        assertEquals("", viewModel.query.value)
        field().assertIsFocused()
        compose.onNodeWithContentDescription(CLEAR_SEARCH).assertDoesNotExist()
    }

    private fun movie() = SearchResult.Media(movie)

    private fun sequel() = SearchResult.Media(sequel)

    private fun result(result: SearchResult) = compose.onNodeWithTag(nextCardTag(result.kind.name, result.key))

    private fun field() = compose.onNode(hasSetTextAction())

    private fun search(query: String) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val images = fakeImageLoader(context, FakeArtBook())
        val scenes = NextSceneLoader(context, images, worker = Dispatchers.Unconfined)
        compose.setContent {
            OverwatchTheme { if (shown) NextSearchScreen(viewModel, images, scenes) }
        }
        compose.runOnUiThread { viewModel.setQuery(query) }
        settle()
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        settle()
    }

    private fun settle() = repeat(4) {
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
    }
}
