package com.garulf.overwatch.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.StreamTarget
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.home.CapsuleStyle
import com.garulf.overwatch.home.GameCapsule
import com.garulf.overwatch.home.HomeShelf
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val OUT_DIR = "build/outputs/roborazzi"
private const val HADES = 1145360

/** Renders the wide Recent tile for a matched game and for an unmatched host app, with code-drawn art. */
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class MoonlightArtScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val hadesApp = HostApp("3", "Hades", false)
    private val desktopApp = HostApp("4", "Desktop", false)
    private val matched = GameEntry("hostapp:hades", "Hades", null, hadesApp, StreamTarget.PerGame(hadesApp), HADES)
    private val unmatched = GameEntry("hostapp:desktop", "Desktop", null, desktopApp, StreamTarget.PerGame(desktopApp))

    private val art = FakeArtBook(
        steam = mapOf(
            SteamArt(HADES, SteamArtKind.TILE_HERO) to FakeArt(0xFF7A3C4F.toInt(), "", colorBottom = 0xFF2A1520.toInt()),
            SteamArt(HADES, SteamArtKind.LOGO) to FakeArt(0x00000000, "HADES"),
        ),
        host = mapOf(
            "3" to FakeArt(0xFF7A3C4F.toInt(), "HADES"),
            "4" to FakeArt(0xFF3C6E8A.toInt(), "DESKTOP", colorBottom = 0xFF1B2F3D.toInt()),
        ),
    )

    @Test
    fun matchedGame() = render(matched, "moonlight-art-matched")

    @Test
    fun unmatchedHostApp() = render(unmatched, "moonlight-art-unmatched")

    @Test
    fun matchedWithoutLogoShowsTheTitle() {
        val noLogo = FakeArtBook(steam = art.steam - SteamArt(HADES, SteamArtKind.LOGO), host = art.host)
        render(matched, "moonlight-art-no-logo", noLogo)
    }

    @Test
    fun heroMissingFallsToTheCapsule() {
        val capsuleOnly = FakeArtBook(
            steam = mapOf(SteamArt(HADES, SteamArtKind.CAPSULE_WIDE) to FakeArt(0xFF5C4A8C.toInt(), "HADES")),
            host = art.host,
        )
        render(matched, "moonlight-art-capsule", capsuleOnly)
    }

    private fun render(entry: GameEntry, name: String, book: FakeArtBook = art) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val loader = fakeImageLoader(context, book)
        compose.setContent {
            OverwatchTheme {
                Box(Modifier.fillMaxSize().background(OverwatchColors.Background).padding(40.dp), contentAlignment = Alignment.CenterStart) {
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        val style = CapsuleStyle(HomeShelf.heroWidth, HomeShelf.height, hero = true, focused = false, tint = OverwatchColors.Pill)
                        GameCapsule(entry, "host", style, loader, onClick = {})
                    }
                }
            }
        }
        repeat(6) {
            compose.mainClock.advanceTimeBy(250)
            compose.waitForIdle()
        }
        Thread.sleep(300)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("$OUT_DIR/$name.png")
    }
}
