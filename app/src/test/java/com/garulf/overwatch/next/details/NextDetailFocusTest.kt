package com.garulf.overwatch.next.details

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.ui.nextCardTag
import com.garulf.overwatch.next.ui.nextRowTag
import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.PlexPerson
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.RelatedRow
import com.garulf.overwatch.plex.play.FULL_CAPS
import com.garulf.overwatch.plex.play.PlexHandoff
import com.garulf.overwatch.plex.play.audio
import com.garulf.overwatch.plex.play.plexDetail
import com.garulf.overwatch.plex.play.subtitle
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.plex.ui.DetailsViewModel
import com.garulf.overwatch.plex.ui.FakePlayDefaults
import com.garulf.overwatch.plex.ui.FakePlexLibrary
import com.garulf.overwatch.plex.ui.SeasonViewModel
import com.garulf.overwatch.plex.ui.ShowViewModel
import com.garulf.overwatch.plex.ui.episodeItem
import com.garulf.overwatch.plex.ui.seasonItem
import com.garulf.overwatch.plex.ui.showItem
import com.garulf.overwatch.plex.ui.useRemoteInput
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.theme.OverwatchTheme
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val MINUTE = 60_000L

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextDetailFocusTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val profile = ProfileId("owner")
    private val handoff = PlexHandoff({ _, _ -> true }, { _, _, _ -> }, { "machine" }, { Instant.EPOCH })
    private val opened = mutableListOf<Page>()
    private var pageShown by mutableStateOf(true)

    private val film = plexItem("1").copy(title = "Arrival", durationMs = 116 * MINUTE, viewOffsetMs = 56 * MINUTE)
    private val cast = PlexRichDetail(cast = listOf(PlexPerson("1", "Amy Adams", "Louise Banks", null)), video = "4K")
    private val related = (21..24).map { plexItem("$it").copy(title = "Related $it") }
    private val seasons = listOf(seasonItem("11", 1), seasonItem("12", 2))

    @Before
    fun remote() = compose.activity.useRemoteInput()

    @Test
    fun castStaysUnderTheHeaderAndPostersTakeTheScreen() {
        showFilm()
        pill(PLAY_KEY).assertIsFocused()
        assertEquals(356.dp, rowTop("people"))
        press(Key.DirectionDown)
        card("people", "cast:0").assertIsFocused()
        assertEquals(356.dp, rowTop("people"))
        press(Key.DirectionDown)
        card("related:0", "21").assertIsFocused()
        assertEquals(88.dp, rowTop("related:0"))
        text("Arrival").assertIsDisplayed()
        press(Key.DirectionUp, times = 2)
        pill(PLAY_KEY).assertIsFocused()
        assertEquals(356.dp, rowTop("people"))
    }

    @Test
    fun backFromARowReturnsToThePills() {
        showFilm()
        press(Key.DirectionDown, times = 2)
        back()
        pill(PLAY_KEY).assertIsFocused()
        assertEquals(356.dp, rowTop("people"))
    }

    @Test
    fun moreOpensItsChoicesAndBackStepsOut() {
        val library = showFilm()
        press(Key.DirectionRight, times = 3)
        pill(MORE_KEY).assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        text("French").assertExists()
        back()
        text("French").assertDoesNotExist()
        text("Audio").assertExists()
        back()
        text("Audio").assertDoesNotExist()
        pill(MORE_KEY).assertIsFocused()

        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf(Triple(1L, 12L, 0L)), library.streamCalls)
        pill(MORE_KEY).assertIsFocused()
    }

    @Test
    fun mediaDetailsOpenAndBackClosesThem() {
        showFilm()
        press(Key.DirectionRight, times = 2)
        press(Key.DirectionCenter)
        val panel = compose.onNodeWithTag(DETAIL_PANEL_TAG).assertIsDisplayed()
        assertEquals(pill(PANEL_KEY).getBoundsInRoot().top - 12.dp, panel.getBoundsInRoot().bottom)
        back()
        compose.onNodeWithTag(DETAIL_PANEL_TAG).assertDoesNotExist()
        pill(PANEL_KEY).assertIsFocused()

        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        compose.onNodeWithTag(DETAIL_PANEL_TAG).assertDoesNotExist()
        text("Mark as watched").assertExists()
    }

    @Test
    fun comingBackReturnsToTheTitleThatWasOpened() {
        showFilm()
        press(Key.DirectionDown, times = 2)
        press(Key.DirectionRight, times = 2)
        press(Key.DirectionCenter)
        assertEquals(listOf<Page>(Page.Details("23")), opened)
        pageShown = false
        settle()
        pageShown = true
        settle()
        card("related:0", "23").assertIsFocused()
        assertEquals(88.dp, rowTop("related:0"))
    }

    @Test
    fun aShowGoesDownToTheSeasonBeingWatched() {
        val library = FakePlexLibrary(showItem()).apply {
            childItems.value = mapOf(
                "5" to seasons,
                "11" to listOf(episodeItem("101", 1, 1, viewCount = 1)),
                "12" to listOf(episodeItem("201", 2, 1)),
            )
            continueItems.value = listOf(episodeItem("201", 2, 1, viewOffsetMs = 5 * MINUTE))
            onRefreshItem = { ItemRefresh.Ok(plexDetail(showItem())) }
        }
        val model = ShowViewModel("5", profile, library, FakePlayDefaults(), handoff, FULL_CAPS)
        render { loader, scenes -> NextShowPage(model, loader, scenes) { opened += it } }
        pill(PLAY_KEY).assertIsFocused()
        press(Key.DirectionDown)
        card(SEASONS_ROW, "12").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf<Page>(Page.Season("12")), opened)
    }

    @Test
    fun losingEveryPillMovesFocusToTheSeasons() {
        val library = FakePlexLibrary(showItem()).apply {
            childItems.value = mapOf("5" to seasons, "11" to listOf(episodeItem("101", 1, 1)), "12" to emptyList())
            onRefreshItem = { ItemRefresh.Ok(plexDetail(showItem())) }
        }
        val model = ShowViewModel("5", profile, library, FakePlayDefaults(), handoff, FULL_CAPS)
        render { loader, scenes -> NextShowPage(model, loader, scenes) { opened += it } }
        pill(PLAY_KEY).assertIsFocused()
        library.childItems.value = mapOf("5" to seasons, "11" to emptyList(), "12" to emptyList())
        settle()
        pill(PLAY_KEY).assertDoesNotExist()
        card(SEASONS_ROW, "11").assertIsFocused()
    }

    @Test
    fun aSeasonStartsOnItsNextEpisodeAndDescribesIt() {
        val season = seasonItem("11", 1)
        val episodes = listOf(
            episodeItem("101", 1, 1, viewCount = 1).copy(summary = "The first day."),
            episodeItem("102", 1, 2).copy(summary = "The second day."),
        )
        val library = FakePlexLibrary(season).apply {
            childItems.value = mapOf("11" to episodes)
            onRefreshItem = { ItemRefresh.Ok(plexDetail(season)) }
        }
        val model = SeasonViewModel("11", profile, library, FakePlayDefaults(), handoff, FULL_CAPS)
        render { loader, scenes -> NextSeasonPage(model, loader, scenes) { opened += it } }
        pill(PLAY_KEY).assertIsFocused()
        text("The second day.").assertDoesNotExist()
        press(Key.DirectionDown)
        card(EPISODES_ROW, "102").assertIsFocused()
        text("The second day.").assertExists()
        press(Key.DirectionLeft)
        text("The first day.").assertExists()
        press(Key.DirectionCenter)
        assertEquals(listOf<Page>(Page.Details("101")), opened)
    }

    @Test
    fun aTitleThatIsGoneSaysSo() {
        val library = FakePlexLibrary(film).apply { onRefreshItem = { ItemRefresh.NotFound } }
        val model = DetailsViewModel("1", profile, library, FakePlayDefaults(), handoff, FULL_CAPS)
        render { loader, scenes -> NextDetailsPage(model, loader, scenes) { opened += it } }
        text("This title is no longer on your Plex server.").assertExists()
        pill(PLAY_KEY).assertDoesNotExist()
    }

    private fun showFilm(): FakePlexLibrary {
        val library = FakePlexLibrary(film).apply {
            onRefreshItem = {
                ItemRefresh.Ok(
                    plexDetail(film, audio(11, "English", selected = true), audio(12, "French"), subtitle(13, "English (SRT)"))
                        .copy(rich = cast),
                )
            }
            relatedRows = listOf(RelatedRow("More like this", related))
        }
        val model = DetailsViewModel("1", profile, library, FakePlayDefaults(), handoff, FULL_CAPS)
        render { loader, scenes -> NextDetailsPage(model, loader, scenes) { opened += it } }
        return library
    }

    private fun render(page: @Composable (ImageLoader, NextSceneLoader) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val loader = ImageLoader.Builder(context).build()
        val scenes = NextSceneLoader(context, loader, Dispatchers.Unconfined)
        compose.setContent {
            OverwatchTheme {
                val saved = rememberSaveableStateHolder()
                if (pageShown) saved.SaveableStateProvider("page") { page(loader, scenes) }
            }
        }
        settle()
    }

    private fun pill(key: String) = compose.onNodeWithTag(nextPillTag(key))

    private fun card(row: String, key: String) = compose.onNodeWithTag(nextCardTag(row, key))

    private fun text(value: String) = compose.onNodeWithText(value)

    private fun rowTop(row: String) = compose.onNodeWithTag(nextRowTag(row)).getBoundsInRoot().top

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
}
