package com.garulf.overwatch.next.stage

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.garulf.overwatch.next.theme.NextDark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BiasTest {
    private val red = Color.hsl(5f, 0.9f, 0.5f)
    private val blue = Color.hsl(230f, 0.9f, 0.5f)
    private val grey = Color(0xFF808080)

    private fun pixels(vararg parts: Pair<Color, Int>) =
        parts.flatMap { (color, count) -> List(count) { color.toArgb() } }.toIntArray()

    private fun assertHue(expected: Float, color: Color) {
        val high = maxOf(color.red, color.green, color.blue)
        val low = minOf(color.red, color.green, color.blue)
        val chroma = high - low
        val sector = when (high) {
            color.red -> (color.green - color.blue) / chroma
            color.green -> 2f + (color.blue - color.red) / chroma
            else -> 4f + (color.red - color.green) / chroma
        }
        assertEquals(expected, (sector * 60f + 360f) % 360f, 4f)
    }

    @Test
    fun takesTheTwoStrongestHues() {
        val bias = biasOf(pixels(red to 60, blue to 30, grey to 200), light = false)
        assertHue(5f, bias.primary)
        assertHue(230f, bias.secondary)
    }

    @Test
    fun oneHueGetsANeighbourInsteadOfNoise() {
        val bias = biasOf(pixels(red to 90, blue to 3), light = false)
        assertHue(5f, bias.primary)
        assertHue(35f, bias.secondary)
    }

    @Test
    fun hueSurvivesTheWrapAroundRed() {
        val bias = biasOf(pixels(Color.hsl(355f, 0.9f, 0.5f) to 50, red to 50), light = false)
        assertHue(0f, bias.primary)
    }

    @Test
    fun greyArtGivesAQuietLight() {
        val bias = biasOf(pixels(grey to 100), light = false)
        val spread = maxOf(bias.primary.red, bias.primary.blue) - minOf(bias.primary.red, bias.primary.blue)
        assertTrue(spread < 0.12f)
    }

    @Test
    fun theRoomIsLitFromOppositeCorners() {
        val bias = Bias(red, blue)
        assertEquals(red.toArgb(), roomColor(1f, 0f, bias, NextDark).toArgb())
        assertEquals(blue.toArgb(), roomColor(0f, 1f, bias, NextDark).toArgb())
        assertEquals(NextDark.room, roomColor(1f, 0f, null, NextDark))
    }

    @Test
    fun theHeroPictureShowsAtTheRightAndGivesWayToTextAndRows() {
        assertTrue(heroVisibility(0.95f, 0.4f, light = false) > 0.95f)
        assertTrue(heroVisibility(0.05f, 0.4f, light = false) < 0.2f)
        assertTrue(heroVisibility(0.95f, 0.05f, light = false) < 0.3f)
        assertTrue(heroVisibility(0.95f, 1f, light = false) < 0.15f)
    }

    @Test
    fun aLightRoomKeepsTheArtFurtherFromTheText() {
        assertTrue(heroVisibility(0.95f, 0.4f, light = true) > 0.95f)
        listOf(0.05f to 0.4f, 0.3f to 0.6f, 0.95f to 0.07f).forEach { (x, y) ->
            assertTrue(heroVisibility(x, y, light = true) < heroVisibility(x, y, light = false))
        }
    }

    @Test
    fun daylightKeepsTheHueAndBrightensTheRest() {
        val night = Color(0xFF274A68)
        val day = night.daylight()
        assertHue(208f, day)
        assertTrue(day.luminance() > 0.4f)
        assertTrue(Color.Black.daylight().luminance() > 0.4f)
    }

    @Test
    fun thePushInStartsAndEndsStill() {
        assertEquals(1f, pushScale(0), 0.0001f)
        assertEquals(1.06f, pushScale(14_000), 0.0001f)
        assertEquals(1f, pushScale(28_000), 0.0001f)
    }
}
