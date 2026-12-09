package com.garulf.overwatch.home

import androidx.compose.ui.graphics.Color
import com.garulf.overwatch.ui.theme.OverwatchColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlowColorTest {
    @Test
    fun lightColorsAreDarkenedToTheCap() {
        val pale = Color(0xFFFFB3C6)
        assertTrue(lightness(clampGlow(pale)) <= 0.451f)
    }

    @Test
    fun whiteAndGrayFallBackToTheAccent() {
        assertEquals(OverwatchColors.Accent, clampGlow(Color.White))
        assertEquals(OverwatchColors.Accent, clampGlow(Color(0xFF808080)))
    }

    @Test
    fun mutedColorsGetASaturationFloor() {
        val muted = Color(0xFF6A7A5A)
        assertTrue(saturation(clampGlow(muted)) >= 0.449f)
    }

    @Test
    fun darkSaturatedColorsKeepTheirHue() {
        val teal = Color(0xFF0E7C86)
        val clamped = clampGlow(teal)
        assertEquals(hue(teal), hue(clamped), 1f)
    }
}
