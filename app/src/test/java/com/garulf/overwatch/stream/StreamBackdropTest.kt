package com.garulf.overwatch.stream

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.Options
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.SteamGridArt
import com.garulf.overwatch.games.StreamTarget
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.ui.theme.OverwatchTheme
import java.util.Collections
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class StreamBackdropTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val app = HostApp("3", "Hades", false)
    private val entry = GameEntry("hostapp:hades", "Hades", null, app, StreamTarget.PerGame(app), 1145360, gridEnabled = true)
    private val steam = SteamArt(1145360, SteamArtKind.BACKDROP)
    private val grid = SteamGridArt("Hades", GridKind.HERO, 1145360)
    private val requested = Collections.synchronizedList(mutableListOf<Any>())
    private var left = 0

    @Test
    fun theProfilesOwnHeroComesFirst() {
        val hero = "https://cdn2.steamgriddb.com/hero.png"
        assertEquals(listOf(hero, steam, grid), streamBackdrops(entry, mapOf(GridKind.HERO to hero)))
        assertEquals(listOf(steam, grid), streamBackdrops(entry, mapOf(GridKind.COVER to hero)))
    }

    @Test
    fun aGameWithoutWideArtHasNoBackdrop() {
        assertEquals(emptyList<Any>(), streamBackdrops(entry.copy(artAppId = null, gridEnabled = false), null))
    }

    @Test
    fun aMissingBackdropFallsToTheNextOne() {
        show(StreamPhase.Connecting("Connecting")) { it is SteamGridArt }
        assertEquals(listOf(steam, grid), requested)
        compose.onNodeWithTag(STREAM_BACKDROP_TAG).assertIsDisplayed()
        compose.onNodeWithText("Connecting").assertIsDisplayed()
    }

    @Test
    fun withNoBackdropTheTitleStillShows() {
        show(StreamPhase.Connecting("Connecting")) { false }
        compose.onNodeWithTag(STREAM_BACKDROP_TAG).assertDoesNotExist()
        compose.onNodeWithText("Hades").assertIsDisplayed()
    }

    @Test
    fun wakingAsksInAModalAndCancelLeaves() {
        show(StreamPhase.Waking("testhost")) { true }
        compose.onNodeWithText("Waking testhost").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals(1, left) }
    }

    private fun show(phase: StreamPhase, serves: (Any) -> Boolean) {
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext())
            .coroutineContext(Dispatchers.Unconfined)
            .components {
                add(recording<SteamArt>(serves), SteamArt::class)
                add(recording<SteamGridArt>(serves), SteamGridArt::class)
            }
            .build()
        compose.setContent {
            OverwatchTheme {
                StreamScreen(
                    phase = phase,
                    title = "Hades",
                    art = Bitmap.createBitmap(8, 12, Bitmap.Config.ARGB_8888).asImageBitmap(),
                    backdrops = listOf(steam, grid),
                    imageLoader = loader,
                    menuOpen = false,
                    stats = null,
                    poorConnection = false,
                    onAnswer = {},
                    onRetry = {},
                    onMenu = {},
                    onLeave = { left++ },
                )
            }
        }
        repeat(4) {
            compose.waitForIdle()
            Thread.sleep(50)
        }
    }

    private fun <T : Any> recording(serves: (Any) -> Boolean): Fetcher.Factory<T> =
        object : Fetcher.Factory<T> {
            override fun create(data: T, options: Options, imageLoader: ImageLoader): Fetcher = Fetcher {
                requested += data
                if (!serves(data)) throw NoSuchElementException("not served")
                ImageFetchResult(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).asImage(), false, DataSource.MEMORY)
            }
        }
}
