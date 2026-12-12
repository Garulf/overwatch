package com.garulf.overwatch.shell

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val TOAST = "Added to the shelf"
private const val CHANNEL_TOLERANCE = 0.02f

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ToastLayerTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val shell = ShellViewModel(flowOf(false))

    private fun render() {
        compose.setContent {
            OverwatchTheme {
                ShellScreen(
                    viewModel = shell,
                    home = { Box(Modifier.fillMaxSize()) { MessageBar(TOAST, Modifier.align(Alignment.BottomEnd)) } },
                    apps = {},
                    settings = {},
                    quickAccess = {},
                    search = {},
                    power = {},
                )
            }
        }
        compose.waitForIdle()
    }

    private fun toastFillBlue(): Float {
        val bounds = compose.onNodeWithText(TOAST).getBoundsInRoot()
        val density = compose.density.density
        val image = compose.onRoot().captureToImage().toPixelMap()
        val x = ((bounds.left - 4.dp).value * density).toInt()
        val y = (((bounds.top + bounds.bottom) / 2).value * density).toInt()
        return image[x, y].blue
    }

    @Test
    fun theToastIsDrawnAboveTheSideMenuBackdrop() {
        render()
        compose.onRoot().captureToImage()
        assertEquals(OverwatchColors.Deep.blue, toastFillBlue(), CHANNEL_TOLERANCE)

        compose.runOnIdle { shell.dispatch(ShellEvent.OpenMenu) }
        compose.waitForIdle()
        compose.onRoot().captureToImage()
        assertEquals(OverwatchColors.Deep.blue, toastFillBlue(), CHANNEL_TOLERANCE)
    }
}
