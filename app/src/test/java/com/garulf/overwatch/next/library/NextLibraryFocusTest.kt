package com.garulf.overwatch.next.library

import android.app.Application
import android.content.Context
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.next.section.SECTION_SETUP_TAG
import com.garulf.overwatch.next.section.sectionCardTag
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.ui.RAIL_HOME
import com.garulf.overwatch.next.ui.nextRailTag
import com.garulf.overwatch.plex.PlexBrowser
import com.garulf.overwatch.plex.PlexCollection
import com.garulf.overwatch.plex.PlexDiscovery
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexSection
import com.garulf.overwatch.plex.PlexShelf
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.plex.ui.FakePlexLibrary
import com.garulf.overwatch.plex.ui.LibraryViewModel
import com.garulf.overwatch.plex.ui.SIGNED_OUT_MOVIES
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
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
class NextLibraryFocusTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val films = (10..25).map { plexItem("$it").copy(title = "Film $it", year = 1990 + it, viewCount = if (it == 12) 1 else 0) }
    private val library = FakePlexLibrary().apply { libraryItems.value = films }
    private val opened = mutableListOf<Page>()
    private val shellEvents = mutableListOf<ShellEvent>()
    private var signIns = 0
    private var overlayOpen by mutableStateOf(false)
    private lateinit var model: LibraryViewModel

    private val browser = PlexBrowser(
        enabled = MutableStateFlow(true),
        viewer = flowOf(PlexViewer(OWNER_PROFILE, "test", "viewer", false)),
        discover = {
            PlexDiscovery(listOf(PlexSection("10", PlexKind.MOVIE, "Films")), listOf(PlexShelf("new", "New releases", films.takeLast(2))))
        },
        collections = { listOf(PlexCollection("98", "Heists", null, "Films", 3), PlexCollection("99", "Road trips", null, "Films", 2)) },
        contents = { _, _ -> films.take(2) },
        history = flowOf(emptyList<PlexItem>()),
        refreshHistory = {},
    )

    @Before
    fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    @After
    fun clear() {
        compose.runOnUiThread { model.viewModelScope.cancel() }
    }

    @Test
    fun itOpensOnTheFirstTitle() {
        render()
        film(10).assertIsFocused()
        compose.onNodeWithText("16 titles").assertExists()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf<Page>(Page.Details("11")), opened)
    }

    @Test
    fun theGridScrollsByWholeRows() {
        render()
        assertEquals(88.dp, film(11).getBoundsInRoot().top)
        press(Key.DirectionDown)
        film(14).assertIsFocused()
        assertEquals(88.dp, film(11).getBoundsInRoot().top)
        press(Key.DirectionDown)
        film(18).assertIsFocused()
        assertEquals(310.dp, film(19).getBoundsInRoot().top)
        press(Key.DirectionDown)
        film(22).assertIsFocused()
        assertEquals(310.dp, film(23).getBoundsInRoot().top)
        press(Key.DirectionUp, times = 3)
        film(10).assertIsFocused()
        assertEquals(88.dp, film(11).getBoundsInRoot().top)
    }

    @Test
    fun leftOpensTheRailAndRightComesBackToTheSameTitle() {
        render()
        press(Key.DirectionDown)
        press(Key.DirectionLeft)
        rail(MenuItem.MOVIES.name).assertIsFocused()
        press(Key.DirectionRight)
        film(14).assertIsFocused()
        press(Key.DirectionLeft)
        back()
        film(14).assertIsFocused()
    }

    @Test
    fun theRailSwitchesSectionsAndItsMarkGoesHome() {
        render()
        press(Key.DirectionLeft)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        rail(RAIL_HOME).requestFocus()
        press(Key.DirectionCenter)
        assertEquals(listOf<ShellEvent>(ShellEvent.Choose(MenuItem.TV_SHOWS), ShellEvent.Choose(MenuItem.HOME)), shellEvents)
    }

    @Test
    fun choosingAnOrderStartsAgainAtTheTop() {
        render()
        press(Key.DirectionDown)
        openMenu("sort")
        press(Key.DirectionDown, times = 2)
        press(Key.DirectionCenter)
        film(25).assertIsFocused()
        assertEquals(88.dp, film(24).getBoundsInRoot().top)
    }

    @Test
    fun aFilterWithNoMatchesStillLeavesAWayOut() {
        render()
        openMenu("filter")
        press(Key.DirectionDown, times = 2)
        press(Key.DirectionCenter)
        compose.onNodeWithText("Nothing matches this filter.").assertExists()
        press(Key.DirectionLeft)
        rail("filter").assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionUp, times = 2)
        press(Key.DirectionCenter)
        film(10).assertIsFocused()
    }

    @Test
    fun backLeavesACollectionForTheOneItCameFrom() {
        render()
        openMenu("browse")
        press(Key.DirectionDown, times = 2)
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        entry("group-99").assertIsFocused()
        press(Key.DirectionCenter)
        film(10).assertIsFocused()
        compose.onNodeWithText("2 titles").assertExists()
        back()
        entry("group-99").assertIsFocused()
    }

    @Test
    fun backClosesAMenuBeforeTheRail() {
        render()
        openMenu("more")
        compose.onNodeWithText("Runtime").assertExists()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Under 90 minutes").assertExists()
        back()
        compose.onNodeWithText("Runtime").assertExists()
        back()
        rail("more").assertIsFocused()
        back()
        film(10).assertIsFocused()
    }

    @Test
    fun aListKeepsTheTitleTheGridWasOn() {
        render()
        press(Key.DirectionDown, times = 3)
        press(Key.DirectionRight)
        film(23).assertIsFocused()
        openMenu("layout")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        film(23).assertIsFocused()
        assertEquals(36.dp, film(23).getBoundsInRoot().run { bottom - top })
    }

    @Test
    fun aTitleThatLeavesTheLibraryPassesFocusToItsNeighbour() {
        render()
        press(Key.DirectionRight)
        library.libraryItems.value = films - films[1]
        settle()
        film(12).assertIsFocused()
    }

    @Test
    fun closingSearchReturnsToTheRail() {
        render()
        rail("search").requestFocus()
        press(Key.DirectionCenter)
        assertEquals(listOf<ShellEvent>(ShellEvent.OpenSearch), shellEvents)
        overlayOpen = true
        settle()
        overlayOpen = false
        settle()
        rail("search").assertIsFocused()
    }

    @Test
    fun withoutPlexThePageOffersToSignIn() {
        library.libraryItems.value = null
        library.status.value = PlexStatus.SignedOut
        render()
        compose.onNodeWithText(SIGNED_OUT_MOVIES).assertExists()
        compose.onNodeWithTag(SECTION_SETUP_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, signIns)
        press(Key.DirectionLeft)
        rail(MenuItem.MOVIES.name).assertIsFocused()
    }

    private fun entry(key: String): SemanticsNodeInteraction = compose.onNodeWithTag(sectionCardTag(key))

    private fun film(key: Int) = entry("title-$key")

    private fun rail(key: String): SemanticsNodeInteraction = compose.onNodeWithTag(nextRailTag(key))

    private fun openMenu(row: String) {
        rail(row).requestFocus()
        press(Key.DirectionCenter)
    }

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        compose.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    private fun settle() = repeat(6) {
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
    }

    private fun render() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val imageLoader = ImageLoader.Builder(context).build()
        val sceneLoader = NextSceneLoader(context, imageLoader, worker = Dispatchers.Unconfined)
        model = LibraryViewModel(PlexKind.MOVIE, OWNER_PROFILE, library, Dispatchers.Unconfined, browser = browser)
        compose.setContent {
            OverwatchTheme {
                NextLibraryScreen(
                    kind = PlexKind.MOVIE,
                    viewModel = model,
                    imageLoader = imageLoader,
                    sceneLoader = sceneLoader,
                    overlayOpen = overlayOpen,
                    onShellEvent = { shellEvents += it },
                    onOpenPage = { opened += it },
                    onSignIn = { signIns++ },
                    onOpenSettings = {},
                    worker = Dispatchers.Unconfined,
                )
            }
        }
        settle()
    }
}
