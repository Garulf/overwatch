package com.garulf.overwatch.screenshots

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.garulf.overwatch.home.NetworkKind
import com.garulf.overwatch.home.RemoteStatus
import com.garulf.overwatch.next.weather.testWeather
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.status.Indicator
import com.garulf.overwatch.status.StatusSettings
import com.garulf.overwatch.status.StatusStrip
import com.garulf.overwatch.status.SystemReadings
import com.garulf.overwatch.status.VisibleItems
import com.garulf.overwatch.ui.WithInterfaceStyle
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

/** Renders the status bar over a stand-in for another app at 1920x1080; writes PNGs only. */
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class StatusBarScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val busy = Brush.horizontalGradient(listOf(Color(0xFF152738), Color(0xFFC98A5E), Color(0xFF6FA8DC)))
    private val door = Indicator("door", "Back door", "mdi:lock", -1, "locked")
    private val readings = SystemReadings(
        NetworkKind.WIFI,
        weather = testWeather,
        unread = 3,
        remote = RemoteStatus(connected = true, batteryPercent = 80),
        profile = OWNER_SEED,
        updatePending = true,
        track = "Song title  ·  Artist",
        syncing = true,
    )

    @Test
    fun bigPicture() = capture("status-bar", InterfaceStyle.BIG_PICTURE, busy)

    @Test
    fun next() = capture("next-status-bar", InterfaceStyle.NEXT, busy)

    @Test
    fun nextOverWhite() = capture("next-status-bar-white", InterfaceStyle.NEXT, Brush.verticalGradient(listOf(Color.White, Color.White)))

    private fun capture(name: String, style: InterfaceStyle, app: Brush) {
        compose.setContent {
            OverwatchTheme {
                WithInterfaceStyle(style) {
                    Box(Modifier.fillMaxSize().background(app)) {
                        StatusStrip(StatusSettings(enabled = true), listOf(door), VisibleItems.everything(listOf(door)), readings)
                    }
                }
            }
        }
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().captureRoboImage("$OUT_DIR/$name.png")
    }
}
