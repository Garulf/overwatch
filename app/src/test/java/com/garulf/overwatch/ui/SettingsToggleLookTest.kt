package com.garulf.overwatch.ui

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.color
import kotlin.math.abs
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
class SettingsToggleLookTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun accentPixels(on: Boolean, accent: Color): Int {
        compose.setContent {
            CompositionLocalProvider(LocalAccent provides accent) {
                SettingsToggle(on = on, rowFocused = false, modifier = Modifier.testTag("toggle"))
            }
        }
        compose.waitForIdle()
        val pixels = compose.onNodeWithTag("toggle").captureToImage().toPixelMap()
        return (0 until pixels.width).sumOf { x -> (0 until pixels.height).count { y -> pixels[x, y].near(accent) } }
    }

    @Test
    fun onUsesTheProfileAccent() {
        assertTrue(accentPixels(on = true, accent = AccentColor.ORANGE.color) > 0)
    }

    @Test
    fun offShowsNoAccent() {
        assertTrue(accentPixels(on = false, accent = AccentColor.ORANGE.color) == 0)
    }

    private fun Color.near(other: Color) =
        abs(red - other.red) < 0.02f && abs(green - other.green) < 0.02f && abs(blue - other.blue) < 0.02f
}
