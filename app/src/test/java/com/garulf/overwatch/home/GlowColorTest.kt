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
    fun whiteAndGrayFallBackToTheAccentHue() {
        assertEquals(hue(OverwatchColors.Accent), hue(clampGlow(Color.White)), 2f)
        assertEquals(hue(OverwatchColors.Accent), hue(clampGlow(Color(0xFF808080))), 2f)
    }

    @Test
    fun nearWhiteAndNearBlackTintsFallBackToTheAccent() {
        assertEquals(hue(OverwatchColors.Accent), hue(clampGlow(Color(0xFFFFFDFD))), 2f)
        assertEquals(hue(OverwatchColors.Accent), hue(clampGlow(Color(0xFF0A0808))), 2f)
    }

    private fun channel(value: Float): Double =
        if (value <= 0.03928f) value / 12.92 else Math.pow((value + 0.055) / 1.055, 2.4)

    private fun contrastWithWhite(color: Color): Double {
        val luminance = 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
        return 1.05 / (luminance + 0.05)
    }

    @Test
    fun clampedGlowKeepsWhiteTextReadableForEveryHue() {
        val hues = (0 until 360 step 30).map { Color.hsv(it.toFloat(), 1f, 1f) }
        (hues + Color.White).forEach { color ->
            val ratio = contrastWithWhite(clampGlow(color))
            assertTrue("contrast $ratio for $color", ratio >= 4.5)
        }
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
