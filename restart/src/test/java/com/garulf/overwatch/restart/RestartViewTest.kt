package com.garulf.overwatch.restart

import android.view.ContextThemeWrapper
import android.view.View.MeasureSpec
import android.widget.ImageView
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class RestartViewTest {
    @Test
    fun markStaysAtSplashCenterWithTheMessageBelowItsOrbit() {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_OverwatchRestart)
        val screen = RestartView(context)
        screen.measure(MeasureSpec.makeMeasureSpec(1920, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY))
        screen.layout(0, 0, 1920, 1080)

        val children = (0 until screen.childCount).map(screen::getChildAt)
        val rings = children.filterIsInstance<ImageView>()
        assertEquals(2, rings.size)
        rings.forEach {
            assertEquals(960f, it.x + it.width / 2f, 0.5f)
            assertEquals(540f, it.y + it.height / 2f, 0.5f)
        }
        val label = children.filterIsInstance<TextView>().single()
        assertEquals("Restarting Overwatch", label.text.toString())
        assertEquals(960f, label.x + label.width / 2f, 0.5f)
        assertTrue(label.y > rings.minOf { it.bottom })
        assertTrue(label.y + label.height < screen.height)
    }
}
