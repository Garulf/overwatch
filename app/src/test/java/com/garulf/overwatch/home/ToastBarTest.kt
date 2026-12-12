package com.garulf.overwatch.home

import android.app.Application
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val LONG_MESSAGE =
    "Switched to Test Person. Apps like YouTube and Plex stay signed in as before, " +
        "and every shelf on Home is rebuilt for this profile from the start."
private const val LINE_HEIGHT_DP = 16

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ToastBarTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test
    fun aLongMessageIsClampedToTwoLines() {
        compose.setContent { OverwatchTheme { ToastBar(LONG_MESSAGE, Modifier) } }
        compose.waitForIdle()
        val text = compose.onNodeWithText(LONG_MESSAGE).getBoundsInRoot()
        assertTrue("text $text is taller than two lines", text.height <= (2 * LINE_HEIGHT_DP).dp)
        assertTrue("text $text did not wrap", text.height > LINE_HEIGHT_DP.dp)
    }
}
