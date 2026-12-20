package com.garulf.overwatch.plex.ui

import android.app.Application
import android.view.View
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.PlexPerson
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.RelatedRow
import com.garulf.overwatch.plex.play.FULL_CAPS
import com.garulf.overwatch.plex.play.PlexHandoff
import com.garulf.overwatch.plex.play.plexDetail
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.LocalRecomposeProbe
import com.garulf.overwatch.ui.PAGE_MORE_TAG
import com.garulf.overwatch.ui.PAGE_TOP_TAG
import com.garulf.overwatch.ui.pageSectionTag
import com.garulf.overwatch.ui.pageTileTag
import com.garulf.overwatch.ui.split.SPLIT_MAIN_TAG
import com.garulf.overwatch.ui.theme.OverwatchTheme
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ShowPageSectionsTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val handoff = PlexHandoff({ _, _ -> true }, { _, _, _ -> }, { "machine" }, { Instant.EPOCH })
    private val show = showItem().copy(summary = "A show about severance.")
    private val seasons = listOf(seasonItem("11", 1), seasonItem("12", 2), seasonItem("13", 3))
    private val episodes = (1..4).map { episodeItem("10$it", 1, it) }
    private val rich = PlexRichDetail(network = "Apple TV+", cast = (1..5).map { PlexPerson("$it", "Actor $it", "Role $it", null) })
    private val library = FakePlexLibrary(show).apply {
        childItems.value = mapOf("5" to seasons, "11" to episodes)
        onRefreshItem = { ItemRefresh.Ok(plexDetail(show).copy(rich = rich)) }
        relatedRows = listOf(RelatedRow("More like this", listOf(showItem().copy(ratingKey = "6", title = "Other"))))
    }
    private val probed = mutableListOf<String>()
    private var openPage by mutableStateOf<Page?>(null)
    private val opened = mutableListOf<Page>()

    @Before
    fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private fun render() {
        val viewModel = ShowViewModel("5", ProfileId("owner"), library, FakePlayDefaults(), handoff, FULL_CAPS)
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent {
            CompositionLocalProvider(LocalRecomposeProbe provides { name: String -> probed += name }) {
                OverwatchTheme { Host(viewModel, loader) }
            }
        }
        settle()
    }

    @Composable
    private fun Host(viewModel: ShowViewModel, loader: ImageLoader) {
        val holder = rememberSaveableStateHolder()
        if (openPage == null) {
            holder.SaveableStateProvider("show") {
                ShowPage(viewModel, loader, onOpenPage = { opened += it; openPage = it })
            }
        } else {
            Box(Modifier.testTag(OTHER_PAGE).focusable())
        }
    }

    private fun settle() = repeat(6) {
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    private fun topOf(tag: String) = compose.onNodeWithTag(tag).getBoundsInRoot().top

    @Test
    fun theFirstScreenNamesTheSectionsWithoutComposingThem() {
        render()
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertIsFocused()
        compose.onNodeWithTag(pageSectionTag(ABOUT_KEY)).assertDoesNotExist()
        compose.onNodeWithTag(PAGE_MORE_TAG).assertIsDisplayed().assertContentDescriptionEquals("Scroll down for About, Cast, More like this")
        assertTrue(probed.none { it.startsWith("section:") })
    }

    @Test
    fun missingSeasonsShowDetailsAndRetryLoadsTheCardsAndPlay() {
        library.childItems.value = emptyMap()
        val response = CompletableDeferred<Unit>()
        library.onRefreshChildren = { response.await() }
        render()
        compose.onNodeWithText("Loading…").assertIsDisplayed()
        compose.onNodeWithText(show.summary!!).assertIsDisplayed()
        compose.onNodeWithText("Try again").assertDoesNotExist()

        response.complete(Unit)
        settle()
        compose.onNodeWithText("Couldn't load seasons").assertIsDisplayed()
        compose.onNodeWithText("Try again").assertIsFocused()
        compose.onNodeWithTag(PAGE_MORE_TAG).assertContentDescriptionEquals("Scroll down for Cast, More like this")

        library.onRefreshChildren = { key ->
            if (key == "5") library.childItems.value = mapOf("5" to seasons, "11" to episodes)
        }
        press(Key.DirectionCenter)
        assertTrue(library.childRefreshes.contains("5" to 0L))
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertIsFocused()
        compose.onNodeWithTag(seasonCardTag("11")).assertIsDisplayed()
        compose.onNodeWithText("Try again").assertDoesNotExist()
        compose.onNodeWithTag(PAGE_MORE_TAG).assertContentDescriptionEquals("Scroll down for About, Cast, More like this")
    }

    @Test
    fun emptySeasonsKeepTheSummaryAndNextEpisodeOnScreen() {
        library.childItems.value = mapOf("5" to emptyList())
        library.onRefreshItem = { ItemRefresh.Ok(plexDetail(show).copy(onDeck = episodes.first())) }
        render()
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertIsFocused()
        compose.onNodeWithText("No seasons available").assertIsDisplayed()
        compose.onNodeWithText("Try again").assertIsDisplayed()
        compose.onNodeWithText(show.summary!!).assertIsDisplayed()
    }

    @Test
    fun seasonsRemainNavigableWithoutAPlayButton() {
        library.childItems.value = mapOf("5" to seasons)
        render()
        compose.onNodeWithTag(seasonCardTag("11")).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf<Page>(Page.Season("11")), opened)
    }

    @Test
    fun downFromTheSeasonsRevealsAboutAndFocusesTheCast() {
        render()
        compose.onNodeWithTag(seasonCardTag("11")).requestFocus()
        settle()
        press(Key.DirectionDown)
        compose.onNodeWithTag(pageTileTag("cast", "cast:0")).assertIsFocused()
        assertEquals(12.dp, topOf(pageSectionTag(ABOUT_KEY)))
        press(Key.DirectionUp)
        compose.onNodeWithTag(seasonCardTag("11")).assertIsFocused()
    }

    @Test
    fun aboutAloneIsStillReachable() {
        library.relatedRows = emptyList()
        library.onRefreshItem = { ItemRefresh.Ok(plexDetail(show).copy(rich = PlexRichDetail(network = "Apple TV+"))) }
        render()
        compose.onNodeWithTag(seasonCardTag("11")).requestFocus()
        settle()
        press(Key.DirectionDown)
        assertEquals(12.dp, topOf(pageSectionTag(ABOUT_KEY)))
        compose.onNodeWithTag(seasonCardTag("11")).assertIsNotFocused()
        press(Key.DirectionUp)
        assertEquals(0.dp, topOf(PAGE_TOP_TAG))
    }

    @Test
    fun aSeasonOpensItsPageAndFocusComesBackToIt() {
        render()
        compose.onNodeWithTag(seasonCardTag("11")).requestFocus()
        settle()
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        compose.onNodeWithTag(seasonCardTag("13")).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf<Page>(Page.Season("13")), opened)
        compose.runOnIdle { openPage = null }
        settle()
        compose.onNodeWithTag(seasonCardTag("13")).assertIsFocused()
    }

    @Test
    fun aRelatedShowOpensItsPageAndFocusComesBack() {
        render()
        compose.onNodeWithTag(seasonCardTag("11")).requestFocus()
        settle()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        compose.onNodeWithTag(pageTileTag("related:0", "6")).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf<Page>(Page.Show("6")), opened)
        compose.runOnIdle { openPage = null }
        settle()
        compose.onNodeWithTag(pageTileTag("related:0", "6")).assertIsFocused()
    }

    private companion object {
        const val OTHER_PAGE = "other-page"
    }
}
