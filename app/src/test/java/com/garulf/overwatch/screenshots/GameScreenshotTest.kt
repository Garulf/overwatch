package com.garulf.overwatch.screenshots

import com.garulf.overwatch.steam.ControllerSupport
import com.garulf.overwatch.steam.SteamStoreInfo
import com.garulf.overwatch.steam.SteamTagWeight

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
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.GameLibrary
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.ui.footer.WithFooter
import kotlinx.coroutines.flow.flowOf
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
        grid = mapOf(
            "heroes" to FakeArt(0xFFBF463B.toInt(), "", colorBottom = 0xFF351527.toInt()),
            "logos" to FakeArt(0, "SMASH"),
        ),
        host = mapOf(
            "42" to FakeArt(0xFF194D69.toInt(), "DESKTOP", colorBottom = 0xFF407FA3.toInt()),
            "43" to FakeArt(0xFF8E3130.toInt(), "SMASH", colorBottom = 0xFF332C44.toInt()),
        ),
        steam = mapOf(
            SteamArt(APP_ID, SteamArtKind.HERO) to FakeArt(0xFF4A6B8C.toInt(), "", colorBottom = 0xFFC98A5E.toInt()),
            SteamArt(APP_ID, SteamArtKind.LOGO) to FakeArt(0x00000000, "TEAM FORTRESS 2"),
            SteamArt(730, SteamArtKind.CAPSULE) to FakeArt(0xFF6A5A3A.toInt(), "CS2"),
            SteamArt(550, SteamArtKind.CAPSULE) to FakeArt(0xFF6A2A2A.toInt(), "L4D2"),
            SteamArt(620, SteamArtKind.CAPSULE) to FakeArt(0xFF3A5A7A.toInt(), "PORTAL 2"),
            SteamArt(1172470, SteamArtKind.CAPSULE) to FakeArt(0xFF7A3A2A.toInt(), "APEX"),
        ),
    )

    @Test
    fun storeDescription() {
        val tags = { ids: List<Int> -> ids.mapIndexed { i, id -> SteamTagWeight(id, 2000 - i * 300) } }
        val steam = FakeSteam(
            listOf(
                game,
                SteamGame(730, "Counter-Strike 2", 900, 0, null),
                SteamGame(550, "Left 4 Dead 2", 300, 0, null),
                SteamGame(620, "Portal 2", 60, 0, null),
                SteamGame(1172470, "Apex Legends", 40, 0, null),
                SteamGame(220, "Half-Life 2", 120, 0, null),
                SteamGame(400, "Portal", 30, 0, null),
            ),
        ).apply {
            infos.value = mapOf(
                APP_ID to SteamStoreInfo(
                    APP_ID,
                    description = "Nine distinct classes provide a broad range of tactical abilities and personalities. " +
                        "Constantly updated with new game modes, maps, equipment and, most importantly, hats!",
                    developers = listOf("Valve"),
                    publishers = listOf("Valve"),
                    franchises = listOf("Team Fortress"),
                    releasedAt = 1_191_999_600_000L,
                    reviewPercent = 91,
                    reviewLabel = "Very Positive",
                    tags = tags(listOf(113, 1663, 3859, 1775)),
                    controller = ControllerSupport.PARTIAL,
                ),
                730 to SteamStoreInfo(730, developers = listOf("Valve"), tags = tags(listOf(1663, 3859, 1775))),
                550 to SteamStoreInfo(550, developers = listOf("Valve"), tags = tags(listOf(3859, 1663))),
                620 to SteamStoreInfo(620, developers = listOf("Valve"), tags = tags(listOf(1664))),
                220 to SteamStoreInfo(220, developers = listOf("Valve"), tags = tags(listOf(1664))),
                400 to SteamStoreInfo(400, developers = listOf("Valve"), tags = tags(listOf(1664))),
                1172470 to SteamStoreInfo(1172470, developers = listOf("Respawn"), tags = tags(listOf(113, 1663, 3859))),
            )
            names.value = mapOf(113 to "Free to Play", 1663 to "FPS", 3859 to "Multiplayer", 1775 to "PvP", 1664 to "Puzzle")
        }
        render(FakeHost(awake), steam = steam)
        focusMain()
        capture("game-store")
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        capture("game-activity")
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        capture("game-store-similar")
    }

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

    @Test
    fun moonlightDesktop() {
        val host = FakeHost(
            HostState.Awake(info.copy(currentGame = "7"), paired = true),
            initialApps = listOf(HostApp("42", "Desktop", true), HostApp("7", game.name, false)),
        )
        render(host, key = "hostapp:desktop")
        focusMain()
        capture("game-moonlight")
    }

    @Test
    fun moonlightGridHero() {
        val app = HostApp("43", "Super Smash Bros. Ultimate", false)
        render(FakeHost(awake, initialApps = listOf(app)), key = "hostapp:super-smash-bros-ultimate", grid = true)
        focusMain()
        capture("game-moonlight-grid")
    }

    @Test
    fun moonlightGameWithLongTitle() {
        val app = HostApp("43", "Super Smash Bros. Ultimate", false)
        render(FakeHost(awake, initialApps = listOf(app)), key = "hostapp:super-smash-bros-ultimate")
        focusMain()
        capture("game-moonlight-long-title")
    }

    private fun render(
        host: FakeHost,
        moonlight: Boolean = true,
        steamLink: Boolean = true,
        steam: FakeSteam = FakeSteam(listOf(game)),
        key: String = "steam:$APP_ID",
        grid: Boolean = false,
    ) {
        leaveTouchMode()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val launcher = GameLauncher(host, RecordingStarter(), recorder = { _, _, _ -> }, findGame = { _, _ -> null }, clock = { Instant.ofEpochMilli(NOW) })
        val packages = PackageCheck { if (it == "com.limelight") moonlight else steamLink }
        val viewModel = GameViewModel(
            key, ProfileId("owner"), GameLibrary(steam, host, gridEnabled = flowOf(grid)), host, FakeDefaults(), launcher, packages,
            compute = kotlinx.coroutines.Dispatchers.Unconfined,
            launchStats = flowOf(listOf(LaunchStat("owner", key, NOW - 2 * HOUR, 12))),
        )
        compose.setContent {
            OverwatchTheme { WithFooter { GamePage(viewModel, fakeImageLoader(context, art), now = { Instant.ofEpochMilli(NOW) }) } }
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
