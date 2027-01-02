package com.garulf.overwatch.screenshots

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.garulf.overwatch.next.player.MINUTE
import com.garulf.overwatch.next.player.testEpisode
import com.garulf.overwatch.plex.player.PlayerScreen
import com.garulf.overwatch.plex.player.PlayerSession
import com.garulf.overwatch.plex.player.UpNext
import com.garulf.overwatch.plex.player.answeringHttp
import com.garulf.overwatch.plex.player.playerSession
import com.garulf.overwatch.plex.player.reportReady
import com.garulf.overwatch.plex.ui.episodeItem
import com.garulf.overwatch.plex.ui.useRemoteInput
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.WithInterfaceStyle
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalTestApi::class)
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextPlayerScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val art = FakeArtBook(
        plex = mapOf("/logo" to FakeArt(0x00000000, "NORTHERN LIGHTS"), "/thumb" to FakeArt(0xFF2E5E6E.toInt(), "S1 E4")),
    )

    private val upcoming = episodeItem("8", 1, 4).copy(
        title = "The Crossing", grandparentTitle = "Northern Lights", thumb = "/thumb",
        summary = "The ferry leaves without the keeper, and someone on the far shore answers the light.",
    )

    @Before
    fun remote() = compose.activity.useRemoteInput()

    @Test
    fun controls() = playing(InterfaceStyle.NEXT) { session ->
        compose.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        capture("next-player")
        compose.runOnIdle { session.reportReady(playing = false, positionMs = 24 * MINUTE) }
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        capture("next-player-paused")
        compose.onNodeWithText("Details").performClick()
        capture("next-player-details")
        compose.onNodeWithText("Back to video").performClick()
        compose.onNodeWithContentDescription("Audio and subtitles").performClick()
        capture("next-player-tracks")
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithContentDescription("More").performClick()
        capture("next-player-more")
        compose.onNodeWithText("Speed").performClick()
        capture("next-player-speed")
    }

    @Test
    fun skippingTheIntro() = playing(InterfaceStyle.NEXT) { session ->
        compose.runOnIdle { session.reportReady(playing = true, positionMs = 2 * MINUTE + 5_000) }
        capture("next-player-skip")
    }

    @Test
    fun bigPictureControls() = playing(InterfaceStyle.BIG_PICTURE) {
        compose.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        capture("player")
        compose.onNodeWithContentDescription("Speed").performClick()
        capture("player-speed")
    }

    @Test
    fun upNextOverTheCredits() = playing(InterfaceStyle.NEXT) { session ->
        compose.runOnIdle {
            session.next = upcoming
            session.reportReady(playing = true, positionMs = 45 * MINUTE)
        }
        capture("next-player-up-next")
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        capture("next-player-up-next-waiting")
    }

    @Test
    fun upNextAfterTheEnd() {
        val loader = fakeImageLoader(compose.activity, art)
        compose.setContent {
            OverwatchTheme {
                WithInterfaceStyle(InterfaceStyle.NEXT) {
                    Box(Modifier.fillMaxSize().background(Color.Black)) { UpNext(upcoming, {}, {}, imageLoader = loader) }
                }
            }
        }
        capture("next-player-up-next-ended")
    }

    @Test
    fun loadError() {
        compose.setContent {
            OverwatchTheme {
                WithInterfaceStyle(InterfaceStyle.NEXT) { PlayerScreen(null, "Couldn't play this video.", {}, {}, {}, {}) }
            }
        }
        capture("next-player-error")
    }

    private fun playing(style: InterfaceStyle, steps: (PlayerSession) -> Unit) {
        val session = compose.runOnIdle { compose.activity.playerSession(testEpisode, http = answeringHttp()) }
        val loader = fakeImageLoader(compose.activity, art)
        try {
            compose.setContent {
                OverwatchTheme {
                    WithInterfaceStyle(style) { PlayerScreen(session, null, {}, {}, {}, {}, loader) }
                }
            }
            compose.runOnIdle {
                session.next = episodeItem("8", 1, 4)
                session.reportReady(playing = true, positionMs = 24 * MINUTE)
            }
            steps(session)
        } finally {
            compose.runOnIdle { session.close() }
        }
    }

    private fun capture(name: String) {
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }
}
