package com.garulf.overwatch.plex.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.lifecycle.viewModelScope
import coil3.ImageLoader
import com.garulf.overwatch.plex.PlexBrowser
import com.garulf.overwatch.plex.PlexCollection
import com.garulf.overwatch.plex.PlexDiscovery
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexSection
import com.garulf.overwatch.plex.PlexShelf
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.plex.play.plexItem
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PlexClientTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val enabled = MutableStateFlow(true)
    private val viewer = PlexViewer(OWNER_PROFILE, "test", "viewer", false)
    private val first = plexItem("1", title = "Lost city").copy(sectionKey = "10")
    private val second = plexItem("2", title = "Far away", viewCount = 1).copy(sectionKey = "11", lastViewedAt = 5000)
    private val movies = listOf(first, second)
    private var opened: Page? = null
    private var historyRefreshes = 0
    private var collectionsLoaded = 0
    private var discoveryLoads = 0
    private var familyTitle = "Family"
    private val browser = PlexBrowser(
        enabled, flowOf(viewer),
        discover = {
            discoveryLoads++
            PlexDiscovery(
                listOf(PlexSection("10", PlexKind.MOVIE, familyTitle), PlexSection("11", PlexKind.MOVIE, "Films")),
                listOf(PlexShelf("new", "New releases", movies)),
            )
        },
        collections = {
            collectionsLoaded++
            listOf(PlexCollection("99", "Road trips", null, "Films"))
        },
        contents = { audience, key ->
            assertEquals(viewer, audience)
            assertEquals("99", key)
            listOf(second)
        },
        history = flowOf(listOf(second)),
        refreshHistory = { historyRefreshes++ },
    )
    private lateinit var model: LibraryViewModel

    @After
    fun clear() {
        compose.runOnUiThread { model.viewModelScope.cancel() }
    }

    private fun render() {
        compose.activity.useRemoteInput()
        val fake = FakePlexLibrary().apply { libraryItems.value = movies }
        model = LibraryViewModel(PlexKind.MOVIE, OWNER_PROFILE, fake, Dispatchers.Unconfined, browser = browser)
        val loader = ImageLoader.Builder(compose.activity).build()
        compose.setContent {
            OverwatchTheme {
                LibraryScreen(PlexKind.MOVIE, model, loader, false, {}, { opened = it }, {})
            }
        }
        settle()
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
    }

    @Test
    fun externalModeKeepsTheExistingGridAndDoesNotRequestDiscovery() {
        enabled.value = false
        render()
        compose.onNodeWithText("RECENTLY ADDED").assertIsSelected()
        compose.onNodeWithText("RECOMMENDED").assertDoesNotExist()
        assertEquals(0, discoveryLoads)
        compose.runOnIdle {
            model.setSort(LibrarySort.UNWATCHED)
            enabled.value = true
        }
        settle()
        compose.onNodeWithText("RECOMMENDED").assertIsSelected()
        assertEquals(2, model.state.value.items?.size)
        assertEquals(1, discoveryLoads)
    }

    @Test
    fun focusChangesTheSpotlightAndOpensTheHighlightedTitle() {
        render()
        compose.onNodeWithText("New releases").assertIsDisplayed()
        compose.onNodeWithTag(posterTag("1")).requestFocus()
        compose.onNodeWithText("Lost city").assertIsDisplayed()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        settle()
        compose.onNodeWithText("Far away").assertIsDisplayed()
        compose.onNodeWithTag(posterTag("2")).assertIsFocused().performClick()
        assertEquals(Page.Details("2"), opened)
        assertEquals(0, collectionsLoaded)
        assertEquals(0, historyRefreshes)
    }

    @Test
    fun libraryFiltersTitlesAndReturnsFocusToTheControl() {
        render()
        compose.onNodeWithText("LIBRARY").requestFocus()
        settle()
        compose.onNodeWithText("ALL TITLES").performClick()
        settle()
        compose.onNodeWithText("Watched").performClick()
        settle()
        compose.waitUntil(timeoutMillis = 5000) {
            compose.onAllNodesWithTag(posterTag("2")).fetchSemanticsNodes().size == 1 &&
                compose.onAllNodesWithTag(posterTag("1")).fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText("WATCHED").assertIsFocused()
    }

    @Test
    fun longLibraryNameLeavesTheFilterAndSortControlsVisible() {
        familyTitle = "Family movies and home videos ".repeat(10).trim()
        render()
        compose.onNodeWithText("LIBRARY").requestFocus()
        settle()
        compose.onNodeWithText("ALL LIBRARIES").performClick()
        settle()
        compose.onNodeWithText(familyTitle).performClick()
        settle()
        compose.onNodeWithText(familyTitle.uppercase()).assertIsDisplayed().assertIsFocused()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        compose.onNodeWithText("ALL TITLES").assertIsDisplayed().assertIsFocused()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        compose.onNodeWithText("SORT BY TITLE").assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun openingACollectionAndGoingBackRestoresItsPoster() {
        render()
        compose.onNodeWithText("COLLECTIONS").requestFocus()
        settle()
        compose.onNodeWithTag("collection-99").performClick()
        settle()
        compose.onNodeWithTag(posterTag("2")).assertIsDisplayed()
        compose.onNodeWithTag(posterTag("1")).assertDoesNotExist()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        compose.onNodeWithTag("collection-99").assertIsFocused()
        assertEquals(1, collectionsLoaded)
    }

    @Test
    fun channelGuideShowsHolidaySetupAndCollectionsOnDemand() {
        render()
        assertEquals(0, collectionsLoaded)
        compose.onNodeWithText("CHANNELS").requestFocus()
        settle()
        compose.onNodeWithText("Movie shuffle").assertIsDisplayed()
        compose.onNodeWithText("Road trips").assertIsDisplayed()
        compose.onNodeWithText("Hallmark Holiday").performClick()
        settle()
        compose.onNodeWithText("Add your holiday movies to Hallmark Holiday in Plex, then reopen Channels.").assertExists()
        assertEquals(1, collectionsLoaded)
    }

    @Test
    fun historyLoadsOnDemandAndOpensThePlayedMovie() {
        render()
        assertEquals(0, historyRefreshes)
        compose.onNodeWithText("RECENTLY PLAYED").requestFocus()
        settle()
        assertEquals(1, historyRefreshes)
        compose.onNodeWithTag(posterTag("1")).assertDoesNotExist()
        compose.onNodeWithTag(posterTag("2")).performClick()
        assertEquals(Page.Details("2"), opened)
    }
}
