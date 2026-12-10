package com.garulf.overwatch.home

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.platform.app.InstrumentationRegistry
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.shell.ShellScreen
import com.garulf.overwatch.shell.ShellViewModel
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.weather.WeatherState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test

class HomeMediaBackFocusTest {
    @get:Rule
    val rule = createComposeRule()

    private fun movie(key: String, viewedAt: Long) = PlexItem(
        ratingKey = key, kind = PlexKind.MOVIE, title = "Movie $key", titleSort = null, year = null, summary = null,
        thumb = null, art = null, durationMs = 6_000_000, addedAt = null, sectionKey = null,
        parentRatingKey = null, grandparentRatingKey = null, parentTitle = null, grandparentTitle = null,
        grandparentThumb = null, grandparentArt = null, index = null, parentIndex = null,
        leafCount = null, childCount = null, resolution = null, viewOffsetMs = 0, viewCount = 0,
        lastViewedAt = viewedAt, viewedLeafCount = null,
    )

    @Test
    fun backFromDetailsFocusesTheSameMediaCapsule() {
        val shell = ShellViewModel(flowOf(false))
        val opened = mutableListOf<Page>()
        val homeViewModel = HomeViewModel(
            apps = MutableStateFlow<List<LaunchableApp>?>(listOf(LaunchableApp("com.example.a", "A.Main", "Alpha", true))),
            launchStats = flowOf(emptyList()),
            appPrefs = flowOf(emptyList()),
            weather = MutableStateFlow(WeatherState(null, null, TemperatureUnit.CELSIUS)),
            lowEffects = flowOf(false),
            launchApp = { LaunchResult.Started },
            refreshWeather = {},
            continueWatching = flowOf(listOf(movie("9", viewedAt = 200), movie("7", viewedAt = 100))),
            openPage = { opened += it; shell.dispatch(ShellEvent.OpenPage(it)) },
        )
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val imageLoader = ImageLoader.Builder(context).build()
        rule.setContent {
            ShellScreen(
                viewModel = shell,
                home = { overlayOpen ->
                    HomeScreen(
                        viewModel = homeViewModel,
                        network = MutableStateFlow(NetworkKind.WIFI),
                        imageLoader = imageLoader,
                        backdropLoader = BackdropArtLoader(context, imageLoader),
                        overlayOpen = overlayOpen,
                        onShellEvent = shell::dispatch,
                        profile = null,
                        onOpenProfiles = {},
                    )
                },
                apps = {},
                settings = {},
                quickAccess = {},
                search = {},
                power = {},
                page = { Column(Modifier.fillMaxSize()) { Text("details-page", Modifier.focusable()) } },
            )
        }
        rule.waitUntil(5_000) { rule.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(isFocused()).assertTextContains("Movie 9", substring = true)

        press(Key.DirectionRight)
        rule.onNode(isFocused()).assertTextContains("Movie 7", substring = true)
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { opened.isNotEmpty() }
        rule.onNodeWithText("details-page").assertExists()
        check(opened == listOf<Page>(Page.Details("7")))

        rule.runOnIdle { shell.dispatch(ShellEvent.Back) }
        rule.waitUntil(5_000) { rule.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(isFocused()).assertTextContains("Movie 7", substring = true)
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }
}
