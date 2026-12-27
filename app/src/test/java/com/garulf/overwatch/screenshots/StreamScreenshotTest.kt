package com.garulf.overwatch.screenshots

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.stream.StreamPhase
import com.garulf.overwatch.stream.StreamScreen
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders the screens shown before a stream starts, over bright art to check the text stays readable, and what shows over it. */
@OptIn(ExperimentalRoborazziApi::class)
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class StreamScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val hero = SteamArt(730, SteamArtKind.BACKDROP)
    private val book = FakeArtBook(steam = mapOf(hero to FakeArt(0xFFE08A10.toInt(), "", colorBottom = 0xFFF2C14E.toInt())))

    @Test
    fun connecting() = capture("stream-connecting", StreamPhase.Connecting("Starting Counter-Strike 2 on testhost"), listOf(hero))

    @Test
    fun connectingWithoutWideArt() = capture("stream-connecting-box-art", StreamPhase.Connecting("Checking testhost"), emptyList())

    @Test
    fun waking() = capture("stream-waking", StreamPhase.Waking("testhost"), listOf(hero))

    @Test
    fun poorConnection() = capture("stream-poor-connection", StreamPhase.Streaming, emptyList(), poorConnection = true)

    private fun capture(name: String, phase: StreamPhase, backdrops: List<Any>, poorConnection: Boolean = false) {
        val boxArt = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF2A4F6E.toInt()) }
        val loader = fakeImageLoader(ApplicationProvider.getApplicationContext(), book)
        compose.setContent {
            OverwatchTheme {
                StreamScreen(
                    phase = phase,
                    title = "Counter-Strike 2",
                    art = boxArt.asImageBitmap(),
                    backdrops = backdrops,
                    imageLoader = loader,
                    menuOpen = false,
                    stats = null,
                    poorConnection = poorConnection,
                    onAnswer = {},
                    onRetry = {},
                    onMenu = {},
                    onLeave = {},
                )
            }
        }
        repeat(6) {
            compose.mainClock.advanceTimeBy(250)
            compose.waitForIdle()
        }
        captureScreenRoboImage("build/outputs/roborazzi/$name.png")
    }
}
