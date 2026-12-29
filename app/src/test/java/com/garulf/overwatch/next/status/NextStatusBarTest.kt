package com.garulf.overwatch.next.status

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.garulf.overwatch.home.NetworkKind
import com.garulf.overwatch.home.RemoteStatus
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextLight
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextStatusBarTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val door = Indicator("door", "Back door", "mdi:lock", -1, "locked")
    private val readings = SystemReadings(
        NetworkKind.WIFI,
        weather = testWeather,
        unread = 3,
        remote = RemoteStatus(connected = true, batteryPercent = 80),
        profile = OWNER_SEED,
        updatePending = true,
        track = "Song  ·  Artist",
    )

    @Test
    fun showsTheSameReadingsAsTheOtherInterface() {
        show(StatusSettings(enabled = true))
        listOf("Search", "Remote connected, battery 80%", "Update available", "Notifications, 3 new", "Wi-Fi", "Back door")
            .forEach { compose.onNodeWithContentDescription(it).assertExists() }
        listOf("6°C", "Song  ·  Artist", "Back door").forEach { compose.onNodeWithText(it).assertExists() }
    }

    @Test
    fun theShadeFadesFromDarkToNothing() {
        show(StatusSettings(enabled = true))
        val shade = column()
        assertTrue("top ${shade.first()}", shade.first() < 0.5f)
        assertEquals(1f, shade.last(), 0.05f)
        shade.zipWithNext { above, below -> assertTrue("$above then $below", below >= above - 0.01f) }
    }

    @Test
    fun aClearBackgroundLeavesTheAppAlone() {
        show(StatusSettings(enabled = true, opacity = 0))
        assertTrue(column().all { it == 1f })
    }

    @Test
    fun strengthKeepsBothEndsOfTheSetting() {
        assertEquals(0f, fadeStrength(0f))
        assertEquals(1f, fadeStrength(1f))
        assertTrue(fadeStrength(0.36f) > 0.36f)
    }

    private fun column(): List<Float> {
        val pixels = compose.onNodeWithTag(APP).captureToImage().toPixelMap()
        return (0 until pixels.height).map { pixels[1, it].red }
    }

    private fun show(settings: StatusSettings) {
        compose.setContent {
            OverwatchTheme {
                WithInterfaceStyle(InterfaceStyle.NEXT) {
                    CompositionLocalProvider(LocalNextTokens provides NextLight) {
                        Box(Modifier.background(Color.White).testTag(APP)) {
                            Column { StatusStrip(settings, listOf(door), VisibleItems.everything(listOf(door)), readings) }
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    private companion object {
        const val APP = "app"
    }
}
