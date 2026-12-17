package com.garulf.overwatch.plex.ui

import android.app.Application
import android.view.View
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.play.FULL_CAPS
import com.garulf.overwatch.plex.play.LinkCapabilities
import com.garulf.overwatch.plex.play.PlexHandoff
import com.garulf.overwatch.plex.play.audio
import com.garulf.overwatch.plex.play.plexDetail
import com.garulf.overwatch.plex.play.plexItem
import com.garulf.overwatch.plex.play.startedItem
import com.garulf.overwatch.plex.play.subtitle
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.modal.CHOICE_MODAL_TAG
import com.garulf.overwatch.ui.split.SPLIT_CHEVRON_TAG
import com.garulf.overwatch.ui.split.SPLIT_GEAR_TAG
import com.garulf.overwatch.ui.theme.OverwatchTheme
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class DetailsPageModalTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private var item = startedItem().copy(title = "Arrival")
    private val handoff = PlexHandoff(
        starter = { _, _ -> true },
        recorder = { _, _, _ -> },
        machineId = { "0123456789abcdef0123456789abcdef01234567" },
        clock = { Instant.EPOCH },
    )

    @Before
    fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private fun render(caps: LinkCapabilities = FULL_CAPS, onOpenPage: (Page) -> Unit = {}) {
        val library = FakePlexLibrary(item).apply {
            onRefreshItem = {
                ItemRefresh.Ok(plexDetail(item, audio(1, "English", selected = true), audio(2, "French"), subtitle(3, "English SDH")))
            }
        }
        val viewModel = DetailsViewModel(item.ratingKey, ProfileId("owner"), library, FakePlayDefaults(), handoff, caps)
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent { OverwatchTheme { DetailsPage(viewModel, loader, onOpenPage, now = { Instant.EPOCH }) } }
        repeat(6) {
            compose.mainClock.advanceTimeBy(250)
            compose.waitForIdle()
        }
    }

    private fun inModal(text: String, unmerged: Boolean = false) =
        compose.onNode(hasText(text) and hasAnyAncestor(hasTestTag(CHOICE_MODAL_TAG)), useUnmergedTree = unmerged)

    @Test
    fun chevronOpensHowToWatchOnResume() {
        render()
        compose.onNodeWithTag(SPLIT_CHEVRON_TAG).performClick()
        compose.waitForIdle()
        inModal("How to watch", unmerged = true).assertExists()
        compose.onAllNodesWithText("Resume").onLast().assertIsFocused()
    }

    @Test
    fun resumePointKeepsTheChevron() {
        render()
        compose.onNodeWithTag(SPLIT_CHEVRON_TAG).assertExists()
    }

    @Test
    fun unwatchedMovieHasNoChevronButKeepsTheGear() {
        item = plexItem(title = "Arrival")
        render(LinkCapabilities(autoplay = false, startAt = false))
        compose.onNodeWithTag(SPLIT_CHEVRON_TAG).assertDoesNotExist()
        compose.onNodeWithTag(SPLIT_GEAR_TAG).assertExists()
    }

    @Test
    fun gearOpensModalTitledWithMovie() {
        render()
        compose.onNodeWithTag(SPLIT_GEAR_TAG).performClick()
        compose.waitForIdle()
        inModal("Arrival", unmerged = true).assertExists()
        compose.onNodeWithText("Audio and subtitles...").assertExists()
        compose.onNodeWithText("Mark as watched").assertExists()
        compose.onNodeWithText("Go to show").assertDoesNotExist()
    }

    @Test
    fun episodeOptionsCloseAndOpenTheParentShow() {
        item = episodeItem("42", season = 2, index = 3, showKey = "15")
        val opened = mutableListOf<Page>()
        render { opened += it }
        compose.onNodeWithTag(SPLIT_GEAR_TAG).performClick()
        compose.onNodeWithText("Go to show").performClick()
        compose.waitForIdle()
        assertEquals(listOf(Page.Show("15")), opened)
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun onlyEpisodesWithAValidSeriesKeyHaveAShowDestination() {
        val episode = episodeItem("42", season = 2, index = 3)
        for (key in listOf(null, "", "0", "-1", "../other", episode.ratingKey, episode.parentRatingKey)) {
            assertNull(episode.copy(grandparentRatingKey = key).parentShowPage())
        }
        assertNull(plexItem(grandparentRatingKey = "15").parentShowPage())
    }

    @Test
    fun audioRowClosesModalAndOpensStreams() {
        render()
        compose.onNodeWithTag(SPLIT_GEAR_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Audio and subtitles...").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("Audio").assertExists()
        compose.onNodeWithText("Subtitles").assertExists()
    }

    @Test
    fun backReturnsFocusToGear() {
        render()
        compose.onNodeWithTag(SPLIT_GEAR_TAG).performClick()
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithTag(SPLIT_GEAR_TAG).assertIsFocused()
        assertEquals(0, compose.onAllNodesWithTagCount(CHOICE_MODAL_TAG))
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTagCount(tag: String) =
        onAllNodes(androidx.compose.ui.test.hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size
}
