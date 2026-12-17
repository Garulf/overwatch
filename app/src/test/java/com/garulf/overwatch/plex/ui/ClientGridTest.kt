package com.garulf.overwatch.plex.ui

import android.app.Application
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.play.plexItem
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ClientGridTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private var entries by mutableStateOf(emptyList<PlexItem>())
    private var openPage by mutableStateOf<Page?>(null)
    private var overlay by mutableStateOf(false)
    private var menuOpens = 0

    private fun render(items: List<PlexItem>, history: Boolean = false) {
        compose.activity.useRemoteInput()
        entries = items
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent {
            OverwatchTheme {
                val holder = rememberSaveableStateHolder()
                if (openPage == null) holder.SaveableStateProvider("library") {
                    val tab = remember { FocusRequester() }
                    val grid = remember { FocusRequester() }
                    Column(Modifier.fillMaxSize()) {
                        Box(
                            Modifier.size(100.dp, 32.dp).testTag("tab").focusRequester(tab)
                                .focusProperties { down = grid }.focusable(),
                        )
                        ClientGrid(
                            entries, "My titles", history, loader, tab, overlay,
                            onOpenMenu = { menuOpens++ },
                            onOpenPage = { openPage = it },
                            modifier = Modifier.weight(1f).focusRequester(grid),
                        )
                    }
                    LaunchedEffect(Unit) { tab.requestFocus() }
                }
            }
        }
        settle()
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    @Test
    fun theTabKeepsInitialFocusAndUpReturnsToIt() {
        render(listOf(plexItem("1")))
        compose.onNodeWithText("MY TITLES").assertIsDisplayed()
        compose.onNodeWithTag("tab").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag(posterTag("1")).assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithTag("tab").assertIsFocused()
    }

    @Test
    fun onlyTheLeftEdgeOpensTheMenuAndTheOverlayBlocksSelection() {
        render(listOf(plexItem("1"), plexItem("2")))
        compose.onNodeWithTag(posterTag("2")).requestFocus()
        press(Key.DirectionLeft)
        assertEquals(0, menuOpens)
        compose.onNodeWithTag(posterTag("1")).assertIsFocused()
        press(Key.DirectionLeft)
        assertEquals(1, menuOpens)
        compose.runOnIdle { overlay = true }
        settle()
        compose.onNodeWithTag(posterTag("1")).performClick()
        assertNull(openPage)
    }

    @Test
    fun episodeHistoryShowsTheSeriesEpisodeAndDateAndOpensTheEpisode() {
        val episode = episodeItem("31", 2, 3).copy(
            title = "The Crossing", grandparentTitle = "A Long Road", lastViewedAt = System.currentTimeMillis(),
        )
        render(listOf(episode), history = true)
        compose.onNodeWithText("A Long Road", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("S2 E3 · The Crossing", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Today", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag(episodeTag("31")).performClick()
        assertEquals(Page.Details("31"), openPage)
    }

    @Test
    fun returningFindsTheSameShowEvenAfterItMovesOffScreenAndAnOverlayIsOpen() {
        val show = showItem("100")
        render(listOf(show))
        compose.onNodeWithTag(posterTag("100")).performClick()
        settle()
        assertEquals(Page.Show("100"), openPage)
        compose.runOnIdle {
            entries = (1..48).map { showItem(it.toString()) } + show
            overlay = true
            openPage = null
        }
        settle()
        compose.onNodeWithTag("tab").assertIsFocused()
        compose.runOnIdle { overlay = false }
        settle()
        compose.onNodeWithTag(posterTag("100")).assertIsDisplayed().assertIsFocused()
    }
}
