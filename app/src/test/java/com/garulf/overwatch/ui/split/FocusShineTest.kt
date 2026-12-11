package com.garulf.overwatch.ui.split

import android.app.Application
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import com.garulf.overwatch.ui.LocalLowEffects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val STEP_MS = 100L
private const val SWEEP_WINDOW_MS = 2_400L
private const val CORNER_PX = 8
private const val GREEN_FILL_RED = 0.349f
private const val SHINE_RED_FLOOR = 0.5f

private val play = SplitButtonUi<String, String>("Play", SplitTone.PLAY, "a", listOf(SplitRow.Pick("a", "Stream")))

/**
 * Reads the brightest pixel along the main segment's top edge, where the shine's frame runs, away
 * from the rounded corners, over every step of the sweep. Robolectric draws a new frame only when
 * an image is captured, so each step captures one; the first capture only flushes the focus change.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class FocusShineTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Before
    fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private fun brightestTopEdgeDuringSweep(lowEffects: Boolean): Float {
        compose.setContent {
            CompositionLocalProvider(LocalLowEffects provides lowEffects) {
                SplitButton(play, onPlay = {}, modals = rememberSplitModalState())
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag(SPLIT_MAIN_TAG).requestFocus()
        compose.mainClock.advanceTimeBy(STEP_MS)
        compose.onNodeWithTag(SPLIT_MAIN_TAG).captureToImage()
        return (1..(SWEEP_WINDOW_MS / STEP_MS)).maxOf {
            compose.mainClock.advanceTimeBy(STEP_MS)
            val pixels = compose.onNodeWithTag(SPLIT_MAIN_TAG).captureToImage().toPixelMap()
            (CORNER_PX until pixels.width - CORNER_PX).maxOf { x -> pixels[x, 1].red }
        }
    }

    @Test
    fun shineCrossesTheTopEdgeAfterFocus() {
        val brightest = brightestTopEdgeDuringSweep(lowEffects = false)
        assertTrue("top edge red $brightest", brightest > SHINE_RED_FLOOR)
    }

    @Test
    fun lowEffectsSkipsTheShine() {
        assertEquals(GREEN_FILL_RED, brightestTopEdgeDuringSweep(lowEffects = true), 0.01f)
    }
}
