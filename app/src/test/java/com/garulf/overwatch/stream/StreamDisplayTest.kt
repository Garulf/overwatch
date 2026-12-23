package com.garulf.overwatch.stream

import android.app.Application
import android.hardware.display.DisplayManager
import android.view.Display
import androidx.activity.ComponentActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDisplayManager
import org.robolectric.shadows.ShadowDisplayManager.ModeBuilder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class StreamDisplayTest {
    @Test
    fun asksForABetterRefreshRateAtTheSameResolution() {
        ShadowDisplayManager.setSupportedModes(
            Display.DEFAULT_DISPLAY,
            mode(0, 3840, 2160, 50f), mode(1, 1920, 1080, 120f), mode(2, 3840, 2160, 60f),
        )
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).create().get()
        assertEquals(DisplayInfo(3840, 2160, 50f, hdr10 = false), tv().streamInfo())
        assertEquals(60f, activity.window.matchRefreshRate(tv(), 60))
        assertEquals(2, activity.window.attributes.preferredDisplayModeId)
    }

    @Test
    fun leavesARateThatFitsAlone() {
        ShadowDisplayManager.setSupportedModes(
            Display.DEFAULT_DISPLAY, mode(0, 3840, 2160, 60f), mode(1, 3840, 2160, 59.94f), mode(2, 3840, 2160, 30f),
        )
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).create().get()
        listOf(60, 30).forEach { fps -> assertEquals(60f, activity.window.matchRefreshRate(tv(), fps)) }
        assertEquals(0, activity.window.attributes.preferredDisplayModeId)
    }

    @Test
    fun assumesAFullHdTvWithoutADisplay() {
        assertEquals(DisplayInfo(1920, 1080, 60f, hdr10 = false), null.streamInfo())
    }

    /** Robolectric's activities have no display of their own. */
    private fun tv(): Display =
        RuntimeEnvironment.getApplication().getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)

    private fun mode(id: Int, width: Int, height: Int, refreshRate: Float): Display.Mode =
        ModeBuilder.modeBuilder(id).setWidth(width).setHeight(height).setRefreshRate(refreshRate).build()
}
