package com.garulf.overwatch.screenshots

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.GameLibrary
import com.garulf.overwatch.games.NativeGame
import com.garulf.overwatch.games.play.GameLauncher
import com.garulf.overwatch.games.play.PackageCheck
import com.garulf.overwatch.games.ui.AndroidGameViewModel
import com.garulf.overwatch.games.ui.FakeDefaults
import com.garulf.overwatch.games.ui.FakeHost
import com.garulf.overwatch.games.ui.FakeSteam
import com.garulf.overwatch.games.ui.GameViewModel
import com.garulf.overwatch.games.ui.RecordingStarter
import com.garulf.overwatch.games.ui.awake
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.next.details.MORE_KEY
import com.garulf.overwatch.next.details.PANEL_KEY
import com.garulf.overwatch.next.details.nextPillTag
import com.garulf.overwatch.next.games.NextAndroidGamePage
import com.garulf.overwatch.next.games.NextGamePage
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.plex.ui.useRemoteInput
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.settings.ui.SETTINGS_DIALOG_TAG
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.steam.ControllerSupport
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.steam.SteamStoreInfo
import com.garulf.overwatch.steam.SteamTagWeight
import com.garulf.overwatch.ui.WithInterfaceStyle
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val HOUR = 3_600_000L

@OptIn(ExperimentalTestApi::class)
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextGamePageScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val now = Instant.now()
    private val palette = listOf(0xFF4A6B8C, 0xFF8A6A3C, 0xFF2E6E5A, 0xFFC9A227, 0xFF7A3C4F, 0xFF3C4F7A).map { it.toInt() }
    private val games = listOf("Outer Wilds", "Hollow Knight", "Portal 2", "Prey", "Subnautica", "Tunic", "Firewatch", "Control")
        .mapIndexed { i, name -> SteamGame(100 + i, name, 1500 - i * 100, 95, now.toEpochMilli() - i * 24 * HOUR) }
    private val hostApps = listOf(HostApp("1", "Outer Wilds", true), HostApp("2", "Desktop", false), HostApp("3", "Portal 2", false))
    private val art = FakeArtBook(
        steam = games.flatMapIndexed { i, game ->
            val color = palette[i % palette.size]
            listOf(
                SteamArt(game.appId, SteamArtKind.CAPSULE) to FakeArt(color, game.name.uppercase()),
                SteamArt(game.appId, SteamArtKind.HERO) to FakeArt(color, "", colorBottom = 0xFFD98A5A.toInt()),
                SteamArt(game.appId, SteamArtKind.LOGO) to FakeArt(0x00000000, game.name.uppercase()),
            )
        }.toMap(),
    )

    @Before
    fun remote() = compose.activity.useRemoteInput()

    @Test
    fun steamGame() {
        showGame("steam:100")
        capture("next-game")
        choose(nextPillTag(PANEL_KEY))
        capture("next-game-details")
        choose(nextPillTag(MORE_KEY))
        capture("next-game-more")
    }

    @Test
    fun similarGames() {
        showGame("steam:100")
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        settle()
        capture("next-game-similar")
    }

    @Test
    fun hostAppProperties() {
        showGame("hostapp:desktop")
        capture("next-game-host-app")
        choose(nextPillTag(MORE_KEY))
        compose.onNodeWithText("Properties").performClick()
        settle()
        compose.onNodeWithTag(SETTINGS_DIALOG_TAG).captureRoboImage("build/outputs/roborazzi/next-game-properties.png")
    }

    @Test
    fun androidGame() {
        val game = NativeGame(LaunchableApp("local.arcade", "Main", "Arcade Runner", true, isGame = true), now.toEpochMilli() - HOUR)
        val model = AndroidGameViewModel(game.app.packageName, flowOf(listOf(game))) { LaunchResult.Started }
        show { images, scenes -> NextAndroidGamePage(model, images, scenes) {} }
        capture("next-game-android")
    }

    private fun showGame(key: String) {
        val steam = FakeSteam(games)
        steam.names.value = mapOf(1 to "Exploration", 2 to "Mystery", 3 to "Space")
        steam.infos.value = games.associate { it.appId to storeInfo(it) }
        val host = FakeHost(awake, initialApps = hostApps)
        val launcher = GameLauncher(host, RecordingStarter(), recorder = { _, _, _ -> }, findGame = { _, _ -> null }, clock = { now })
        val model = GameViewModel(
            key, ProfileId("owner"), GameLibrary(steam, host, Dispatchers.Unconfined), host, FakeDefaults(), launcher, PackageCheck { true },
            compute = Dispatchers.Unconfined,
            launchStats = flowOf(listOf(LaunchStat("owner", "steam:100", now.toEpochMilli() - HOUR, 12))),
        )
        show { images, scenes -> NextGamePage(model, images, scenes) {} }
    }

    private fun storeInfo(game: SteamGame) = SteamStoreInfo(
        appId = game.appId,
        description = "Explore a small solar system stuck in a loop, and work out why it keeps starting over.",
        developers = listOf("Test Studio"),
        publishers = listOf("Test Publisher"),
        releasedAt = Instant.parse("2020-06-18T00:00:00Z").toEpochMilli(),
        reviewPercent = 95,
        reviewLabel = "Very Positive",
        tags = listOf(SteamTagWeight(1, 100), SteamTagWeight(2, 80), SteamTagWeight(3, 60)),
        controller = ControllerSupport.FULL,
    )

    private fun show(page: @Composable (ImageLoader, NextSceneLoader) -> Unit) {
        val images = fakeImageLoader(compose.activity, art)
        val scenes = NextSceneLoader(compose.activity, images, Dispatchers.Unconfined)
        compose.setContent { OverwatchTheme { WithInterfaceStyle(InterfaceStyle.NEXT) { modes.Page { page(images, scenes) } } } }
        settle()
    }

    private fun choose(tag: String) {
        compose.onNodeWithTag(tag).performClick()
        settle()
    }

    private fun settle() = repeat(8) {
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
    }

    private val modes = BothModes(settle = ::settle) { name ->
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    private fun capture(name: String) = modes.capture(name)
}
