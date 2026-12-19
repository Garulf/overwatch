package com.garulf.overwatch.screenshots

import android.app.Application
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.NativeGame
import com.garulf.overwatch.games.GameFilter
import com.garulf.overwatch.games.GameLibrary
import com.garulf.overwatch.games.play.GameLauncher
import com.garulf.overwatch.games.ui.AndroidGamePage
import com.garulf.overwatch.games.ui.AndroidGameViewModel
import com.garulf.overwatch.games.ui.FakeHost
import com.garulf.overwatch.games.ui.FakeSteam
import com.garulf.overwatch.games.ui.GamesScreen
import com.garulf.overwatch.games.ui.GamesViewModel
import com.garulf.overwatch.games.ui.RecordingStarter
import com.garulf.overwatch.games.ui.awake
import com.garulf.overwatch.games.ui.gameTag
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.steam.SteamStatus
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.ui.footer.WithFooter
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val HOUR = 3_600_000L
private const val DAY = 24 * HOUR
private val NOW = System.currentTimeMillis()
private const val OUT_DIR = "build/outputs/roborazzi"

/** Renders the Games screen at 1920x1080 with code-drawn art; writes PNGs only. */
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class GamesScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val palette = listOf(0xFF4A6B8C, 0xFF8A6A3C, 0xFF2E6E5A, 0xFFC9A227, 0xFF7A3C4F, 0xFF3C4F7A, 0xFF5C4A8C, 0xFF6B5A44)
        .map { it.toInt() }
    private val titles = listOf(
        "Alien Isolation", "Balatro", "Control", "Cyberpunk 2077", "Deep Rock Galactic", "Dishonored", "DOOM", "Elden Ring",
        "Half-Life 2", "Hades", "Hollow Knight", "Left 4 Dead 2", "Max Payne 3", "Outer Wilds", "Portal 2", "Prey",
        "Stardew Valley", "Team Fortress 2", "Terraria", "The Witcher 3", "Titanfall 2", "Vampire Survivors", "Warframe", "Wolfenstein II",
    )
    private val games = titles.mapIndexed { i, title ->
        SteamGame(
            appId = 100 + i,
            name = title,
            playtimeForeverMin = 600 + i * 50,
            playtime2WeeksMin = if (i % 5 == 0) 216 else 0,
            lastPlayedAt = NOW - i * DAY,
        )
    }
    private val hostApps = titles.filterIndexed { i, _ -> i % 3 == 0 }.mapIndexed { n, title -> HostApp("$n", title, false) }

    private val local = NativeGame(LaunchableApp("local.arcade", "Main", "Arcade Runner", true, isGame = true))

    private val art = FakeArtBook(
        banners = mapOf(local.app.packageName to FakeArt(0xFF296B71.toInt(), "ARCADE RUNNER")),
        steam = games.associate { SteamArt(it.appId, SteamArtKind.CAPSULE) to FakeArt(palette[it.appId % palette.size], it.name.uppercase()) },
    )

    @Test
    fun androidGame() {
        leaveTouchMode()
        val model = AndroidGameViewModel(local.app.packageName, kotlinx.coroutines.flow.flowOf(listOf(local))) { LaunchResult.Started }
        val loader = fakeImageLoader(compose.activity, art)
        compose.setContent { OverwatchTheme { WithFooter { AndroidGamePage(model, loader) } } }
        compose.waitUntil(5000) { model.state.value.game != null }
        settle()
        capture("game-android")
    }

    @Test
    fun all() {
        render(FakeHost(awake, initialApps = hostApps), SteamStatus.Ready)
        focus(games[3])
        capture("games-all")
    }

    @Test
    fun installed() {
        render(FakeHost(HostState.NotSetUp, initialApps = null), SteamStatus.NotSetUp, listOf(), GameFilter.INSTALLED)
        capture("games-installed")
    }

    @Test
    fun streams() {
        render(FakeHost(awake, initialApps = hostApps), SteamStatus.Ready, filter = GameFilter.STREAMS)
        focus(games[3])
        capture("games-streams")
    }

    @Test
    fun asleep() {
        render(FakeHost(HostState.Asleep, initialApps = hostApps), SteamStatus.Ready)
        focus(games[0])
        capture("games-asleep")
    }

    @Test
    fun notSetUp() {
        render(FakeHost(HostState.NotSetUp, hostConfig = null, initialApps = null), SteamStatus.NotSetUp, owned = null)
        capture("games-not-set-up")
    }

    private fun render(host: FakeHost, status: SteamStatus, owned: List<SteamGame>? = games, filter: GameFilter = GameFilter.ALL) {
        leaveTouchMode()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val steam = FakeSteam(owned, status)
        val launcher = GameLauncher(host, RecordingStarter(), recorder = { _, _, _ -> }, findGame = { _, _ -> null }, clock = { Instant.ofEpochMilli(NOW) })
        val viewModel = GamesViewModel(
            ProfileId("owner"), GameLibrary(steam, host), steam, host, launcher, workDispatcher = Dispatchers.Unconfined,
            installed = kotlinx.coroutines.flow.flowOf(if (owned == null) emptyList() else listOf(local)),
        )
        viewModel.setFilter(filter)
        compose.setContent {
            OverwatchTheme {
                Box(Modifier.fillMaxSize().background(OverwatchColors.Background)) {
                    GamesScreen(
                        viewModel, fakeImageLoader(context, art), overlayOpen = false,
                        onOpenMenu = {}, onOpenPage = {}, onSetUpSteam = {},
                    )
                }
            }
        }
        settle()
        Thread.sleep(SETTLE_MS)
        settle()
    }

    @OptIn(ExperimentalTestApi::class)
    private fun focus(game: SteamGame) {
        compose.onNodeWithTag(gameTag("steam:${game.appId}")).requestFocus()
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
        const val SETTLE_MS = 300L
    }
}
