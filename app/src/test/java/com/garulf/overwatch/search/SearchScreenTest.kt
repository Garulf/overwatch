package com.garulf.overwatch.search

import android.app.Application
import android.view.View
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel as storedViewModel
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.plexItem
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.shell.ShellScreen
import com.garulf.overwatch.shell.ShellViewModel
import com.garulf.overwatch.ui.footer.FOOTER_TAG
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SearchScreenTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val plexApp = LaunchableApp("pkg.plex", "Main", "Plex", isLeanback = true)
    private val movie = plexItem(ratingKey = "10", kind = PlexKind.MOVIE, title = "Plex Movie")
    private val video = YouTubeVideo("v0000000001", ChannelId("UC0000000000000000000001"), "Channel", "Plex tips", 1L)

    private lateinit var viewModel: SearchViewModel
    private val shell = ShellViewModel(flowOf(false))

    @After
    fun tearDown() {
        compose.runOnUiThread {
            viewModel.viewModelScope.cancel()
            shell.viewModelScope.cancel()
        }
    }

    private fun render(
        query: String,
        apps: List<LaunchableApp> = listOf(plexApp),
        inShell: Boolean = false,
        movies: Flow<List<PlexItem>> = flowOf(listOf(movie)),
    ) {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        val factory = SearchViewModel.Factory {
            SearchViewModel(
                apps = MutableStateFlow(apps),
                movies = movies,
                shows = MutableStateFlow(emptyList()),
                games = MutableStateFlow(emptyList()),
                launchApp = { LaunchResult.Started },
                openPage = { shell.dispatch(ShellEvent.OpenPage(it)) },
                rankDispatcher = Dispatchers.Unconfined,
                videos = MutableStateFlow(listOf(video)),
            ).also { viewModel = it }
        }
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        shell.dispatch(ShellEvent.OpenSearch)
        compose.setContent {
            OverwatchTheme {
                if (inShell) {
                    ShellScreen(
                        viewModel = shell, home = {}, apps = {}, settings = {}, quickAccess = {}, power = {},
                        search = { SearchScreen(storedViewModel(factory = factory), loader) },
                    )
                } else {
                    SearchScreen(storedViewModel(factory = factory), loader)
                }
            }
        }
        compose.runOnUiThread { viewModel.setQuery(query) }
        compose.waitForIdle()
    }

    @Test
    fun emptySearchKeepsTheFieldFocusedAndExplainsHowToStart() {
        render("", inShell = true)
        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.onNodeWithText("KEYBOARD").assertExists()
        compose.onNodeWithText("Search your library").assertExists()
        compose.onNodeWithText(NO_RESULTS).assertDoesNotExist()
    }

    @Test
    fun resultsIncludeTheTitleAlongsideTheType() {
        render("plex")
        compose.onNodeWithTag(searchResultTag(SearchResult.App(plexApp))).assertTextContains(plexApp.label)
        compose.onNodeWithTag(searchResultTag(SearchResult.Media(movie))).assertTextContains(movie.title)
        compose.onNodeWithTag(searchResultTag(SearchResult.Video(video))).assertTextContains(video.title)
    }

    @Test
    fun aQueryWithNoMatchesSaysNoResultsAndShowsNoTabs() {
        render("zzz")
        compose.onNodeWithText(NO_RESULTS).assertExists()
        compose.onNodeWithTag(searchTabTag(SearchTab.ALL)).assertDoesNotExist()
    }

    @Test
    fun onlyTabsWithResultsAreShown() {
        render("plex")
        compose.onNodeWithText(NO_RESULTS).assertDoesNotExist()
        compose.onNodeWithTag(searchTabTag(SearchTab.ALL)).assertExists()
        compose.onNodeWithTag(searchTabTag(SearchTab.APPS)).assertExists()
        compose.onNodeWithTag(searchTabTag(SearchTab.MOVIES_TV)).assertExists()
        compose.onNodeWithTag(searchTabTag(SearchTab.VIDEOS)).assertExists()
        compose.onNodeWithTag(searchTabTag(SearchTab.GAMES)).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp-land-television-xhdpi")
    fun wideResultArtLeavesRoomForTheTypeLabel() {
        render("plex")
        val label = compose.onNodeWithText("MOVIE", useUnmergedTree = true).getBoundsInRoot()
        assertTrue("movie label was clipped: $label", label.height >= 9.dp)
    }

    @Test
    fun footerFollowsTheFocusedResultAction() {
        render("plex", inShell = true)
        compose.onNodeWithTag(searchResultTag(SearchResult.App(plexApp))).requestFocus()
        compose.onNodeWithText("LAUNCH").assertExists()
        compose.onNodeWithText("OPTIONS").assertExists()

        compose.onNodeWithTag(searchResultTag(SearchResult.Media(movie))).requestFocus()
        compose.onNodeWithText("OPEN").assertExists()
        compose.onNodeWithText("OPTIONS").assertDoesNotExist()

        compose.onNodeWithTag(searchResultTag(SearchResult.Video(video))).requestFocus()
        compose.onNodeWithText("PLAY").assertExists()
        compose.onNodeWithText("OPTIONS").assertDoesNotExist()
    }

    @Test
    fun focusingATabSelectsItAndShowsOnlyItsResults() {
        render("plex")
        compose.onNodeWithTag(searchResultTag(SearchResult.App(plexApp))).assertExists()
        compose.onNodeWithTag(searchTabTag(SearchTab.VIDEOS)).requestFocus()
        compose.waitForIdle()
        compose.onNodeWithTag(searchTabTag(SearchTab.VIDEOS)).assertIsSelected()
        compose.onNodeWithTag(searchResultTag(SearchResult.Video(video))).assertExists()
        compose.onNodeWithTag(searchResultTag(SearchResult.App(plexApp))).assertDoesNotExist()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun downFromTheFieldLandsOnTheSelectedTab() {
        render("plex")
        compose.onNodeWithTag(searchTabTag(SearchTab.VIDEOS)).requestFocus()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).requestFocus()
        press(Key.DirectionDown)
        compose.onNodeWithTag(searchTabTag(SearchTab.VIDEOS)).assertIsFocused()
        compose.onNodeWithTag(searchTabTag(SearchTab.VIDEOS)).assertIsSelected()
    }

    @Test
    fun upFromTheFirstResultRowReturnsToTheSelectedTab() {
        render("plex")
        compose.onNodeWithTag(searchTabTag(SearchTab.VIDEOS)).requestFocus()
        compose.waitForIdle()
        compose.onNodeWithTag(searchResultTag(SearchResult.Video(video))).requestFocus()
        press(Key.DirectionUp)
        compose.onNodeWithTag(searchTabTag(SearchTab.VIDEOS)).assertIsFocused()
        compose.onNodeWithTag(searchTabTag(SearchTab.VIDEOS)).assertIsSelected()
    }

    @Test
    fun downReturnsToTheSameResultUntilTheTabChanges() {
        render("plex")
        val movieResult = compose.onNodeWithTag(searchResultTag(SearchResult.Media(movie)))
        movieResult.requestFocus()
        press(Key.DirectionUp)
        compose.onNodeWithTag(searchTabTag(SearchTab.ALL)).assertIsFocused()
        press(Key.DirectionDown)
        movieResult.assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithTag(searchTabTag(SearchTab.VIDEOS)).requestFocus()
        compose.waitForIdle()
        press(Key.DirectionDown)
        compose.onNodeWithTag(searchResultTag(SearchResult.Video(video))).assertIsFocused()
    }

    @Test
    fun okEntersTheSelectedResultsAndUpReturnsThroughTheTabToTheField() {
        render("plex")
        val videos = compose.onNodeWithTag(searchTabTag(SearchTab.VIDEOS))
        videos.requestFocus()
        compose.waitForIdle()
        press(Key.DirectionCenter)
        compose.onNodeWithTag(searchResultTag(SearchResult.Video(video))).assertIsFocused()
        press(Key.DirectionUp)
        videos.assertIsFocused()
        press(Key.DirectionUp)
        compose.onNode(hasSetTextAction()).assertIsFocused()
    }

    private fun dispatch(event: ShellEvent) {
        compose.runOnIdle { shell.dispatch(event) }
        compose.waitForIdle()
    }

    @Test
    fun backRestoresTheQueryTabScrollAndFocusedResultUntilSearchCloses() {
        val movies = (1..RESULT_COUNT).map { movie.copy(ratingKey = "$it", title = "Plex Movie $it") }
        render("plex", inShell = true, movies = flowOf(movies))
        val tab = compose.onNodeWithTag(searchTabTag(SearchTab.MOVIES_TV))
        tab.requestFocus()
        compose.waitForIdle()
        compose.onNodeWithTag(searchResultTag(SearchResult.Media(movies.first()))).requestFocus()
        repeat(5) { press(Key.DirectionDown) }
        press(Key.DirectionRight)
        val focused = requireNotNull(focusedTag())
        val top = compose.onNodeWithTag(focused).getBoundsInRoot().top

        press(Key.DirectionCenter)
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        dispatch(ShellEvent.Back)
        compose.onNode(hasSetTextAction()).assertTextContains("plex")
        tab.assertIsSelected()
        compose.onNodeWithTag(focused).assertIsFocused()
        assertEquals(top, compose.onNodeWithTag(focused).getBoundsInRoot().top)

        dispatch(ShellEvent.Back)
        dispatch(ShellEvent.OpenSearch)
        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.onNodeWithText("Search your library").assertExists()
    }

    @Test
    fun backFollowsTheResultKeyWhenUsageChangesAndFallsBackIfTheResultDisappears() {
        val second = movie.copy(ratingKey = "11", title = "Plex Sequel")
        val movies = MutableStateFlow(listOf(movie, second))
        render("plex", inShell = true, movies = movies)
        val result = compose.onNodeWithTag(searchResultTag(SearchResult.Media(second)))
        result.requestFocus()
        press(Key.DirectionCenter)
        compose.runOnIdle { movies.value = listOf(movie, second.copy(viewCount = 3)) }
        dispatch(ShellEvent.Back)
        result.assertIsFocused()
        press(Key.DirectionCenter)
        compose.runOnIdle { movies.value = listOf(movie) }
        dispatch(ShellEvent.Back)
        compose.onNode(hasSetTextAction()).assertIsFocused()
    }

    @Test
    fun profileSwitchWhileOnDetailsDropsTheSearchSession() {
        render("plex", inShell = true)
        compose.onNodeWithTag(searchResultTag(SearchResult.Media(movie))).requestFocus()
        press(Key.DirectionCenter)
        dispatch(ShellEvent.ProfileSwitched)
        dispatch(ShellEvent.OpenSearch)
        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.onNodeWithText("Search your library").assertExists()
    }

    @Test
    fun movingDownTheResultsKeepsTheFocusedTileAboveTheFooter() {
        val tools = (1..RESULT_COUNT).map { LaunchableApp("pkg.tool$it", "Main", "Plex Tool $it", isLeanback = true) }
        render("plex tool", apps = tools, inShell = true)
        compose.onNode(hasSetTextAction()).requestFocus()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        val footerTop = compose.onNodeWithTag(FOOTER_TAG).getBoundsInRoot().top
        var moves = 0
        while (moves < MAX_MOVES) {
            val focused = compose.onNode(isFocused()).getBoundsInRoot()
            assertTrue("focused tile ends at ${focused.bottom}, the footer starts at $footerTop", focused.bottom <= footerTop)
            val before = focusedTag()
            press(Key.DirectionDown)
            if (focusedTag() == before) break
            moves++
        }
        assertTrue("focus moved down only $moves times", moves > 3)
    }

    private fun focusedTag() = compose.onNode(isFocused()).fetchSemanticsNode().config.getOrNull(SemanticsProperties.TestTag)

    private companion object {
        const val RESULT_COUNT = 48
        const val MAX_MOVES = 12
    }
}
