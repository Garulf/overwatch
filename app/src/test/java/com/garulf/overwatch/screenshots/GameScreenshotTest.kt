package com.garulf.overwatch.screenshots

import android.app.Application
import android.view.View
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.games.GameLibrary
import com.garulf.overwatch.games.play.GameLauncher
import com.garulf.overwatch.games.play.PackageCheck
import com.garulf.overwatch.games.ui.FakeDefaults
import com.garulf.overwatch.games.ui.FakeHost
import com.garulf.overwatch.games.ui.FakeSteam
import com.garulf.overwatch.games.ui.GamePage
import com.garulf.overwatch.games.ui.GameViewModel
import com.garulf.overwatch.games.ui.RecordingStarter
import com.garulf.overwatch.games.ui.awake
import com.garulf.overwatch.games.ui.info
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.ui.split.SPLIT_GEAR_TAG
import com.garulf.overwatch.ui.split.SPLIT_MAIN_TAG
import com.garulf.overwatch.ui.theme.OverwatchTheme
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
private val NOW = System.currentTimeMillis()
private const val OUT_DIR = "build/outputs/roborazzi"
private const val APP_ID = 440

/** Renders the game page at 1920x1080 with code-drawn art; writes PNGs only. */
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class GameScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val art = FakeArtBook(
        steam = mapOf(
            SteamArt(APP_ID, SteamArtKind.HERO) to FakeArt(0xFF4A6B8C.toInt(), "", colorBottom = 0xFFC98A5E.toInt()),
            SteamArt(APP_ID, SteamArtKind.LOGO) to FakeArt(0x00000000, "TEAM FORTRESS 2"),
        ),
    )

    private val game = SteamGame(APP_ID, "Team Fortress 2", playtimeForeverMin = 2550, playtime2WeeksMin = 216, lastPlayedAt = NOW - 3 * HOUR)

    @Test
    fun play() {
        render(FakeHost(awake))
        focusMain()
        capture("game-play")
    }

    @Test
    fun wakeAndPlay() {
        render(FakeHost(HostState.Asleep))
        focusMain()
        capture("game-wake-and-play")
    }

    @Test
    fun resume() {
        render(FakeHost(HostState.Awake(info.copy(currentGame = "7"), paired = true)))
        focusMain()
        capture("game-resume")
    }

    @Test
    fun cantStream() {
        render(FakeHost(awake), moonlight = false, steamLink = false)
        focusMain()
        capture("game-cant-stream")
    }

    @Test
    fun playFromOpen() {
        render(FakeHost(awake))
        focusMain()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        capture("game-play-from")
    }

    @Test
    fun optionsOpen() {
        render(FakeHost(HostState.Asleep))
        compose.onNodeWithTag(SPLIT_GEAR_TAG).requestFocus()
        settle()
        press(Key.DirectionCenter)
        capture("game-options")
    }

    private fun render(host: FakeHost, moonlight: Boolean = true, steamLink: Boolean = true) {
        leaveTouchMode()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val launcher = GameLauncher(host, RecordingStarter(), recorder = { _, _, _ -> }, findGame = { _, _ -> null }, clock = { Instant.ofEpochMilli(NOW) })
        val packages = PackageCheck { if (it == "com.limelight") moonlight else steamLink }
        val viewModel = GameViewModel(
            "steam:$APP_ID", ProfileId("owner"), GameLibrary(FakeSteam(listOf(game)), host), host, FakeDefaults(), launcher, packages,
        )
        compose.setContent {
            OverwatchTheme { GamePage(viewModel, fakeImageLoader(context, art), now = { Instant.ofEpochMilli(NOW) }) }
        }
        compose.waitUntil(WAIT_MS) { compose.onAllNodesWithTag(SPLIT_MAIN_TAG).fetchSemanticsNodes().isNotEmpty() }
        settle()
    }

    @OptIn(ExperimentalTestApi::class)
    private fun focusMain() {
        compose.onNodeWithTag(SPLIT_MAIN_TAG).requestFocus()
        settle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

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
        const val WAIT_MS = 5_000L
    }
}
