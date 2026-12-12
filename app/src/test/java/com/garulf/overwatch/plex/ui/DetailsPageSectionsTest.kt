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
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
import com.garulf.overwatch.plex.play.plexItem
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.LocalRecomposeProbe
import com.garulf.overwatch.ui.PAGE_MORE_TAG
import com.garulf.overwatch.ui.PAGE_TOP_TAG
import com.garulf.overwatch.ui.pageSectionTag
import com.garulf.overwatch.ui.pageTileTag
import com.garulf.overwatch.ui.split.SPLIT_GEAR_TAG
import com.garulf.overwatch.ui.split.SPLIT_MAIN_TAG
import com.garulf.overwatch.ui.theme.OverwatchTheme
import java.time.Instant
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
class DetailsPageSectionsTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val handoff = PlexHandoff({ _, _ -> true }, { _, _, _ -> }, { "machine" }, { Instant.EPOCH })
    private val movie = plexItem(ratingKey = "7", title = "Arrival").copy(summary = "A linguist meets visitors.", sectionKey = "1")
    private val cast = (1..8).map { PlexPerson("$it", "Actor $it", "Role $it", null) }
    private val rich = PlexRichDetail(tagline = "Why are they here?", cast = cast, studio = "FilmNation")
    private val similar = (20..25).map { plexItem(ratingKey = "$it", title = "Similar $it") }
    private val library = FakePlexLibrary(movie).apply {
        onRefreshItem = { ItemRefresh.Ok(plexDetail(movie).copy(rich = rich)) }
        relatedRows = listOf(RelatedRow("More like this", similar))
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
        val viewModel = DetailsViewModel("7", ProfileId("owner"), library, FakePlayDefaults(), handoff, FULL_CAPS)
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent {
            CompositionLocalProvider(LocalRecomposeProbe provides { name: String -> probed += name }) {
                OverwatchTheme { Host(viewModel, loader) }
            }
        }
        settle()
    }

    @Composable
    private fun Host(viewModel: DetailsViewModel, loader: ImageLoader) {
        val holder = rememberSaveableStateHolder()
        if (openPage == null) {
            holder.SaveableStateProvider("details") {
                DetailsPage(viewModel, loader, onOpenPage = { opened += it; openPage = it })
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

    private fun tile(section: String, key: String) = compose.onNodeWithTag(pageTileTag(section, key))

    private fun topOf(tag: String) = compose.onNodeWithTag(tag).getBoundsInRoot().top

    @Test
    fun theFirstScreenNamesTheSectionsWithoutComposingThem() {
        render()
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertIsFocused()
        compose.onNodeWithTag(pageSectionTag("people")).assertDoesNotExist()
        compose.onNodeWithTag(pageSectionTag("related:0")).assertDoesNotExist()
        compose.onNodeWithTag(PAGE_MORE_TAG).assertIsDisplayed().assertContentDescriptionEquals("Scroll down for Cast & crew, More like this")
        assertTrue(probed.none { it.startsWith("section:") })
    }

    @Test
    fun noScrollCueForAnItemWithNothingBelowPlay() {
        library.onRefreshItem = { ItemRefresh.Ok(plexDetail(movie)) }
        library.relatedRows = emptyList()
        render()
        compose.onNodeWithTag(PAGE_MORE_TAG).assertDoesNotExist()
    }

    @Test
    fun downFromPlayEntersTheCastWithItsHeaderNearTheTop() {
        render()
        press(Key.DirectionDown)
        tile("people", "cast:0").assertIsFocused()
        assertEquals(12.dp, topOf(pageSectionTag("people")))
    }

    @Test
    fun downFromTheGearAlsoEntersTheCast() {
        render()
        compose.onNodeWithTag(SPLIT_GEAR_TAG).requestFocus()
        settle()
        press(Key.DirectionDown)
        assertTrue(probed.contains("section:people"))
        compose.onNodeWithTag(pageSectionTag("people")).assertExists()
        assertEquals(12.dp, topOf(pageSectionTag("people")))
    }

    @Test
    fun upFromTheCastGoesBackToPlayAndTheTop() {
        render()
        press(Key.DirectionDown)
        repeat(6) { press(Key.DirectionRight) }
        tile("people", "cast:6").assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertIsFocused()
        assertEquals(0.dp, topOf(PAGE_TOP_TAG))
    }

    @Test
    fun aRowRestoresItsLastTile() {
        render()
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        tile("people", "cast:2").assertIsFocused()
        press(Key.DirectionUp)
        press(Key.DirectionDown)
        tile("people", "cast:2").assertIsFocused()
    }

    @Test
    fun downMovesOneSectionAtATime() {
        render()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        tile("related:0", "20").assertIsFocused()
        assertEquals(12.dp, topOf(pageSectionTag("related:0")))
        press(Key.DirectionUp)
        tile("people", "cast:0").assertIsFocused()
    }

    @Test
    fun backFromASectionReturnsToPlay() {
        render()
        press(Key.DirectionDown)
        tile("people", "cast:0").assertIsFocused()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertIsFocused()
        assertEquals(0.dp, topOf(PAGE_TOP_TAG))
    }

    @Test
    fun aPosterOpensItsPageAndFocusComesBackToIt() {
        render()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        tile("related:0", "21").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf<Page>(Page.Details("21")), opened)
        compose.onNodeWithTag(OTHER_PAGE).assertExists()
        compose.runOnIdle { openPage = null }
        settle()
        tile("related:0", "21").assertIsFocused()
    }

    private companion object {
        const val OTHER_PAGE = "other-page"
    }
}
