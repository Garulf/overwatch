package com.garulf.overwatch.screenshots

import android.app.Application
import android.view.View
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.FULL_CAPS
import com.garulf.overwatch.plex.play.PlexHandoff
import com.garulf.overwatch.plex.play.audio
import com.garulf.overwatch.plex.play.plexDetail
import com.garulf.overwatch.plex.play.subtitle
import com.garulf.overwatch.plex.ui.DetailsPage
import com.garulf.overwatch.plex.ui.DetailsViewModel
import com.garulf.overwatch.plex.ui.FakePlayDefaults
import com.garulf.overwatch.plex.ui.FakePlexLibrary
import com.garulf.overwatch.ui.split.SPLIT_GEAR_TAG
import com.garulf.overwatch.ui.split.SPLIT_MAIN_TAG
import com.garulf.overwatch.plex.ui.ShowPage
import com.garulf.overwatch.plex.ui.ShowViewModel
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.ui.footer.WithFooter
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.Instant
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val HOUR = 3_600_000L
private const val MINUTE = 60_000L
private val NOW = System.currentTimeMillis()
private const val OUT_DIR = "build/outputs/roborazzi"

/** Renders the Plex details page and show page at 1920x1080 with code-drawn art; writes PNGs only. */
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class DetailsScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val profile = ProfileId("owner")
    private val handoff = PlexHandoff(
        starter = { _, _ -> true },
        recorder = { _, _, _ -> },
        machineId = { "0123456789abcdef0123456789abcdef01234567" },
        clock = { Instant.ofEpochMilli(NOW) },
    )

    private val art = FakeArtBook(
        plex = mapOf(
            "/art/101" to FakeArt(0xFF9DB8C8.toInt(), "", colorBottom = 0xFFE8B8A0.toInt()),
            "/art/5" to FakeArt(0xFF5C4A8C.toInt(), "", colorBottom = 0xFFD98A5A.toInt()),
            "/logo/101" to FakeArt(0x00000000, "ARRIVAL"),
            "/logo/5" to FakeArt(0x00000000, "SEVERANCE"),
            "/ep/1" to FakeArt(0xFF2F5D50.toInt(), "S1 E1"),
            "/ep/2" to FakeArt(0xFF6B5A44.toInt(), "S1 E2"),
            "/ep/3" to FakeArt(0xFF3C4F7A.toInt(), "S1 E3"),
            "/ep/4" to FakeArt(0xFF7A3C4F.toInt(), "S1 E4"),
        ),
    )

    private val streams = arrayOf(
        audio(11, "English (AC3 5.1)", selected = true),
        audio(12, "French (AAC Stereo)"),
        subtitle(13, "English (SRT)"),
    )

    private fun movie(started: Boolean, summary: String? = SUMMARY) = PlexItem(
        ratingKey = "101", kind = PlexKind.MOVIE, title = "Arrival", titleSort = null, year = 2016, summary = summary,
        thumb = null, art = "/art/101", durationMs = 116 * MINUTE, addedAt = null, sectionKey = "1",
        parentRatingKey = null, grandparentRatingKey = null, parentTitle = null, grandparentTitle = null,
        grandparentThumb = null, grandparentArt = null, index = null, parentIndex = null, leafCount = null,
        childCount = null, resolution = "1080", viewOffsetMs = if (started) 40 * MINUTE else 0, viewCount = 0,
        lastViewedAt = if (started) NOW - 2 * HOUR else null, viewedLeafCount = null,
    )

    @Test
    fun movieResume() {
        renderDetails(movie(started = true), logo = true)
        focus(SPLIT_MAIN_TAG)
        capture("details-resume")
    }

    @Test
    fun moviePlay() {
        renderDetails(movie(started = false), logo = true)
        focus(SPLIT_MAIN_TAG)
        capture("details-play")
    }

    @Test
    fun movieGearFocused() {
        renderDetails(movie(started = false), logo = true)
        focus(SPLIT_GEAR_TAG)
        capture("details-gear")
    }

    @Test
    fun movieWithoutLogo() {
        renderDetails(movie(started = false), logo = false)
        focus(SPLIT_MAIN_TAG)
        capture("details-no-logo")
    }

    @Test
    fun howToWatchOpen() {
        renderDetails(movie(started = true), logo = true)
        focus(SPLIT_MAIN_TAG)
        pressRight()
        pressEnter()
        capture("details-how-to-watch")
    }

    @Test
    fun optionsOpen() {
        renderDetails(movie(started = true), logo = true)
        focus(SPLIT_GEAR_TAG)
        pressEnter()
        capture("details-options")
    }

    @Test
    fun audioSubtitlePicker() {
        renderDetails(movie(started = true), logo = true)
        focus(SPLIT_MAIN_TAG)
        focus(SPLIT_GEAR_TAG)
        pressEnter()
        pressEnter()
        capture("details-picker")
    }

    @Test
    fun showPage() {
        val library = FakePlexLibrary(show()).apply {
            childItems.value = mapOf("5" to seasons, "11" to episodes(11, 1), "12" to episodes(12, 2))
            onRefreshItem = { ItemRefresh.Ok(plexDetail(show()).copy(clearLogo = "/logo/5")) }
        }
        leaveTouchMode()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val viewModel = ShowViewModel("5", profile, library, FakePlayDefaults(), handoff, FULL_CAPS)
        compose.setContent {
            OverwatchTheme { WithFooter { ShowPage(viewModel, fakeImageLoader(context, art), onOpenPage = {}, now = { NOW }) } }
        }
        settle()
        focus(SPLIT_MAIN_TAG)
        capture("show-page")
    }

    private fun show() = movie(started = false).copy(
        ratingKey = "5", kind = PlexKind.SHOW, title = "Severance", art = "/art/5", leafCount = 19, childCount = 2,
        viewOffsetMs = 0,
    )

    private val seasons = listOf(1, 2).map { n ->
        movie(false).copy(ratingKey = "1$n", kind = PlexKind.SEASON, title = "Season $n", index = n, parentRatingKey = "5")
    }

    private fun episodes(seasonKey: Int, season: Int) = (1..4).map { n ->
        movie(false).copy(
            ratingKey = "${seasonKey}0$n", kind = PlexKind.EPISODE, title = "Episode $n", thumb = "/ep/$n", art = null,
            index = n, parentIndex = season, parentRatingKey = seasonKey.toString(), grandparentRatingKey = "5",
            durationMs = 46 * MINUTE, viewCount = if (n == 1) 1 else 0, viewOffsetMs = if (n == 2) 20 * MINUTE else 0,
        )
    }

    private fun renderDetails(item: PlexItem, logo: Boolean) {
        val library = FakePlexLibrary(item).apply {
            onRefreshItem = {
                ItemRefresh.Ok(plexDetail(item, *streams).copy(clearLogo = if (logo) "/logo/101" else null))
            }
        }
        leaveTouchMode()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val viewModel = DetailsViewModel("101", profile, library, FakePlayDefaults(), handoff, FULL_CAPS)
        compose.setContent {
            OverwatchTheme { WithFooter { DetailsPage(viewModel, fakeImageLoader(context, art), now = { Instant.ofEpochMilli(NOW) }) } }
        }
        settle()
    }

    @OptIn(ExperimentalTestApi::class)
    private fun focus(tag: String) {
        compose.onNodeWithTag(tag).requestFocus()
        settle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    private fun pressRight() = press(Key.DirectionRight)
    private fun pressDown() = press(Key.DirectionDown)
    private fun pressEnter() = press(Key.DirectionCenter)

    private fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private fun settle() {
        repeat(6) {
            compose.mainClock.advanceTimeBy(250)
            compose.waitForIdle()
        }
    }

    private fun capture(name: String) {
        compose.onRoot().captureRoboImage("$OUT_DIR/$name.png")
    }

    private companion object {
        const val SUMMARY = "When twelve mysterious spacecraft touch down around the world, an expert linguist is " +
            "recruited by the military to determine whether they come in peace or are a threat."
    }
}
