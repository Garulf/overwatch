package com.garulf.overwatch.plex.ui

import android.app.Application
import android.view.View
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onChildren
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
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.plexItem
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.shell.ShellScreen
import com.garulf.overwatch.shell.ShellViewModel
import com.garulf.overwatch.ui.footer.FOOTER_TAG
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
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
class LibraryScreenFocusTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val movies = (1..24).map { plexItem(ratingKey = "$it", title = "Movie %02d".format(it)) }
    private val resuming = (101..103).map { plexItem(ratingKey = "$it", title = "Resume $it", viewOffsetMs = 40 * 60_000L) }

    private lateinit var viewModel: LibraryViewModel

    @After
    fun tearDown() {
        compose.runOnUiThread { viewModel.viewModelScope.cancel() }
    }

    private fun render(continuing: List<com.garulf.overwatch.plex.PlexItem> = emptyList(), inShell: Boolean = false) {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        val library = FakePlexLibrary().apply {
            libraryItems.value = movies
            continueItems.value = continuing
        }
        viewModel = LibraryViewModel(PlexKind.MOVIE, ProfileId("owner"), library, sortDispatcher = Dispatchers.Unconfined)
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        val shell = ShellViewModel(flowOf(false)).apply { dispatch(ShellEvent.Choose(MenuItem.MOVIES)) }
        compose.setContent {
            OverwatchTheme {
                if (inShell) {
                    ShellScreen(
                        viewModel = shell, home = {}, apps = {}, settings = {}, quickAccess = {}, search = {}, power = {},
                        library = { kind, overlayOpen ->
                            LibraryScreen(kind, viewModel, loader, overlayOpen, onOpenMenu = {}, onOpenPage = {}, onSignIn = {})
                        },
                    )
                } else {
                    LibraryScreen(PlexKind.MOVIE, viewModel, loader, overlayOpen = false, onOpenMenu = {}, onOpenPage = {}, onSignIn = {})
                }
            }
        }
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun opensAtTheFirstPosterAndRemembersTheColumnAcrossTheSortRow() {
        render()
        val first = viewModel.state.value.items!!.first()
        compose.onNodeWithTag(posterTag(first.ratingKey)).assertIsFocused()
        press(Key.DirectionRight)
        val second = viewModel.state.value.items!![1]
        press(Key.DirectionUp)
        compose.onNodeWithText(LibrarySort.RECENTLY_ADDED.label).assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithTag(posterTag(second.ratingKey)).assertIsFocused()
    }

    @Test
    fun focusingASortPillSelectsIt() {
        render()
        compose.onNodeWithText(LibrarySort.A_TO_Z.label).requestFocus()
        compose.waitForIdle()
        assertEquals(LibrarySort.A_TO_Z, viewModel.state.value.sort)
        compose.onNodeWithText(LibrarySort.A_TO_Z.label).assertIsSelected()
        press(Key.DirectionRight)
        assertEquals(LibrarySort.UNWATCHED, viewModel.state.value.sort)
    }

    @Test
    fun upFromTheFirstPosterRowReturnsToTheSelectedPill() {
        render()
        compose.onNodeWithText(LibrarySort.A_TO_Z.label).requestFocus()
        compose.waitForIdle()
        compose.onNodeWithTag(posterTag("1")).requestFocus()
        press(Key.DirectionUp)
        compose.onNodeWithText(LibrarySort.A_TO_Z.label).assertIsFocused()
        assertEquals(LibrarySort.A_TO_Z, viewModel.state.value.sort)
    }

    @Test
    fun upFromTheContinueRowReturnsToTheSelectedPill() {
        render(resuming)
        compose.onNodeWithText(LibrarySort.A_TO_Z.label).requestFocus()
        compose.waitForIdle()
        compose.onNodeWithTag(continueTag("102")).requestFocus()
        press(Key.DirectionUp)
        compose.onNodeWithText(LibrarySort.A_TO_Z.label).assertIsFocused()
        assertEquals(LibrarySort.A_TO_Z, viewModel.state.value.sort)
        press(Key.DirectionDown)
        compose.onNodeWithTag(continueTag("102")).assertIsFocused()
    }

    @Test
    fun openingOnTheContinueRowKeepsItsSectionLabelBelowThePills() {
        render(resuming)
        compose.onNodeWithTag(continueTag("101")).assertIsFocused()
        val pillsBottom = compose.onNodeWithText(LibrarySort.RECENTLY_ADDED.label).getUnclippedBoundsInRoot().bottom
        val label = compose.onNodeWithText("CONTINUE WATCHING").getUnclippedBoundsInRoot()
        assertTrue("label top ${label.top} is under the pills ending at $pillsBottom", label.top >= pillsBottom)
    }

    @Test
    fun theArtHasRoomForTheFocusRingAboveAndBelow() {
        render(resuming)
        val texts = compose.onNodeWithTag(continueTag("101"), useUnmergedTree = true).onChildren()
        val kind = texts[0].getUnclippedBoundsInRoot()
        val title = texts[1].getUnclippedBoundsInRoot()
        val artAndRoom = title.top - kind.bottom
        assertTrue("label to title is $artAndRoom", artAndRoom >= 107.dp + 18.dp)
    }

    @Test
    fun movingDownTheGridKeepsTheFocusedPosterAboveTheFooter() {
        render(inShell = true)
        compose.onNodeWithTag(posterTag("1")).requestFocus()
        compose.waitForIdle()
        val footerTop = compose.onNodeWithTag(FOOTER_TAG).getBoundsInRoot().top
        repeat(4) { step ->
            val focused = compose.onNode(isFocused()).getBoundsInRoot()
            assertTrue("row ${step + 1} ends at ${focused.bottom}, the footer starts at $footerTop", focused.bottom <= footerTop)
            press(Key.DirectionDown)
        }
    }

    @Test
    fun theLibraryOffersSearchAndOpensAFocusedPoster() {
        render(inShell = true)
        compose.onNodeWithText("SEARCH").assertExists()
        compose.onNodeWithTag(posterTag("1")).requestFocus()
        compose.waitForIdle()
        compose.onNodeWithText("OPEN").assertExists()
        compose.onNodeWithText("BACK").assertExists()
    }
}
