package com.garulf.overwatch.search

import android.app.Application
import android.view.View
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.requestFocus
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.plexItem
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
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

    @After
    fun tearDown() {
        compose.runOnUiThread { viewModel.viewModelScope.cancel() }
    }

    private fun render(query: String) {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        viewModel = SearchViewModel(
            apps = MutableStateFlow(listOf(plexApp)),
            movies = MutableStateFlow(listOf(movie)),
            shows = MutableStateFlow(emptyList()),
            games = MutableStateFlow(emptyList()),
            launchApp = { LaunchResult.Started },
            openPage = {},
            rankDispatcher = Dispatchers.Unconfined,
            videos = MutableStateFlow(listOf(video)),
        )
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent { OverwatchTheme { SearchScreen(viewModel, loader) } }
        compose.runOnUiThread { viewModel.setQuery(query) }
        compose.waitForIdle()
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
}
