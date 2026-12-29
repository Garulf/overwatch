package com.garulf.overwatch.screenshots

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.next.details.NextDetailsPage
import com.garulf.overwatch.next.details.NextSeasonPage
import com.garulf.overwatch.next.details.NextShowPage
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.PlexPerson
import com.garulf.overwatch.plex.PlexRating
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.RatingSource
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
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val MINUTE = 60_000L

/** Renders the Next interface's film, show and season pages at the TV's 1920x1080. Writes PNGs only; it asserts nothing. */
@OptIn(ExperimentalTestApi::class)
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextDetailScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val profile = ProfileId("owner")
    private val handoff = PlexHandoff({ _, _ -> true }, { _, _, _ -> }, { "machine" }, { Instant.EPOCH }, builtIn = flowOf(true))
    private val colors = listOf(0xFF7FA08C, 0xFF3C6E8F, 0xFF6A4C93, 0xFFE8B04A, 0xFFB5543C, 0xFF2F5D50, 0xFF9DB4C8)
    private val art = FakeArtBook(
        plex = mapOf(
            "/art/1" to FakeArt(0xFF9DB8C8.toInt(), "", colorBottom = 0xFFE8B8A0.toInt()),
            "/art/5" to FakeArt(0xFF5C4A8C.toInt(), "", colorBottom = 0xFFD98A5A.toInt()),
            "/logo/5" to FakeArt(0x00000000, "SEVERANCE"),
        ) + (0..9).flatMap { index ->
            val color = colors[index % colors.size].toInt()
            listOf("/poster/$index" to FakeArt(color, "FILM $index"), "/still/$index" to FakeArt(color, "E$index"), "/people/$index" to FakeArt(color, ""))
        },
    )
    private val people = listOf("Amy Adams", "Jeremy Renner", "Forest Whitaker", "Michael Stuhlbarg", "Tzi Ma", "Abigail Pniowsky", "Mark O'Brien", "Julia Scarlett Dan")
        .mapIndexed { index, name -> PlexPerson("$index", name, "Role $index", "/people/$index".takeIf { index != 3 }) }
    private val rich = PlexRichDetail(
        contentRating = "PG-13",
        genres = listOf("Drama", "Science Fiction", "Mystery"),
        cast = people,
        ratings = listOf(PlexRating(RatingSource.IMDB, critic = false, value = 7.9)),
        video = "4K · Dolby Vision",
        audio = "English (TrueHD 7.1)",
    )
    private val film = plexItem("1").copy(
        title = "Arrival", year = 2016, art = "/art/1", durationMs = 116 * MINUTE, viewOffsetMs = 56 * MINUTE, resolution = "4k",
        summary = "A linguist is asked to talk to visitors who answer only in shapes, and finds that the answers change the " +
            "questions she thought she was asking. The longer she listens, the less certain she is of what comes first, the " +
            "sentence or the thing it describes. Meanwhile the rest of the world is running out of patience with both of them.",
    )
    private val related = (0..9).map { plexItem("2$it").copy(title = "Film $it", year = 2010 + it, thumb = "/poster/$it") }
    private val show = showItem().copy(
        title = "Severance", year = 2022, art = "/art/5", leafCount = 19, viewedLeafCount = 10, durationMs = null, resolution = null,
        summary = "Mark leads a team of office workers whose memories have been surgically divided between their work and personal lives.",
    )
    private val seasons = (1..2).map {
        seasonItem("1$it", it).copy(leafCount = 10, viewedLeafCount = if (it == 1) 10 else 1, thumb = "/poster/$it", parentTitle = "Severance", art = "/art/5")
    }
    private val episodes = (1..8).map {
        episodeItem("20$it", 2, it, viewCount = if (it == 1) 1 else 0, viewOffsetMs = if (it == 2) 20 * MINUTE else 0)
            .copy(title = "Episode title $it", thumb = "/still/$it", summary = "The team returns to the office and nothing is where they left it. Mark asks about the elevator.")
    }

    @Test
    fun film() {
        showFilm()
        capture("film")
        press(Key.DirectionRight, times = 2)
        press(Key.DirectionCenter)
        capture("film-media")
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        capture("film-more")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        capture("film-audio")
    }

    @Test
    fun filmRows() {
        showFilm()
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        capture("film-cast")
        press(Key.DirectionDown)
        capture("film-related")
    }

    @Test
    fun show() {
        val model = ShowViewModel("5", profile, library(), FakePlayDefaults(), handoff, FULL_CAPS)
        render { loader, scenes -> NextShowPage(model, loader, scenes) {} }
        capture("show")
        press(Key.DirectionDown)
        capture("show-seasons")
    }

    @Test
    fun season() {
        val model = SeasonViewModel("12", profile, library(), FakePlayDefaults(), handoff, FULL_CAPS)
        render { loader, scenes -> NextSeasonPage(model, loader, scenes) {} }
        capture("season")
        press(Key.DirectionDown)
        capture("season-episodes")
    }

    private fun library() = FakePlexLibrary(film, show, seasons[1]).apply {
        childItems.value = mapOf("5" to seasons, "11" to emptyList(), "12" to episodes)
        relatedRows = listOf(RelatedRow("More like this", related))
        onRefreshItem = { key ->
            ItemRefresh.Ok(
                when (key) {
                    "1" -> plexDetail(
                        film,
                        audio(11, "English (TrueHD 7.1)", selected = true), audio(12, "French (AAC Stereo)"), subtitle(13, "English (SRT)"),
                    ).copy(rich = rich)
                    "5" -> plexDetail(show).copy(clearLogo = "/logo/5", rich = rich.copy(network = "Apple TV+", releaseDate = "2022-02-18"))
                    else -> plexDetail(seasons[1])
                },
            )
        }
    }

    private fun showFilm() {
        val model = DetailsViewModel("1", profile, library(), FakePlayDefaults(), handoff, FULL_CAPS)
        render { loader, scenes -> NextDetailsPage(model, loader, scenes) {} }
    }

    private fun render(page: @Composable (ImageLoader, NextSceneLoader) -> Unit) {
        compose.activity.useRemoteInput()
        val context = ApplicationProvider.getApplicationContext<Application>()
        val loader = fakeImageLoader(context, art)
        val scenes = NextSceneLoader(context, loader, Dispatchers.Unconfined)
        compose.setContent { OverwatchTheme { modes.Page { page(loader, scenes) } } }
        settle()
    }

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        compose.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    private fun settle() = repeat(8) {
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
    }

    private val modes = BothModes(settle = ::settle) { name ->
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/next-detail-$name.png")
    }

    private fun capture(name: String) = modes.capture(name)
}
