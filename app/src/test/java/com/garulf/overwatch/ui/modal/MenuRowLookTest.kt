package com.garulf.overwatch.ui.modal

import android.app.Application
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.OverwatchTheme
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
class MenuRowLookTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val currentFill = Color(0xFF3D4450)

    private fun render(current: Boolean) = compose.setContent {
        OverwatchTheme { MenuRow("Label", onClick = {}, modifier = Modifier.testTag("row"), current = current) }
    }.also { compose.waitForIdle() }

    private fun rowPixels() = compose.onNodeWithTag("row").captureToImage().toPixelMap()

    @Test
    fun anUnfocusedCurrentRowHasTheCurrentFill() {
        render(current = true)
        assertTrue(rowPixels()[2, 2].near(currentFill))
    }

    @Test
    fun anUnfocusedCurrentRowHasWhiteText() {
        render(current = true)
        val pixels = rowPixels()
        assertTrue((0 until pixels.width).any { x -> (0 until pixels.height).any { y -> pixels[x, y].near(Color.White) } })
    }

    @Test
    fun anOrdinaryRowHasTheRaisedFill() {
        render(current = false)
        assertTrue(rowPixels()[2, 2].near(OverwatchColors.MenuRaised))
    }

    private fun Color.near(other: Color) =
        abs(red - other.red) < 0.02f && abs(green - other.green) < 0.02f && abs(blue - other.blue) < 0.02f
}
