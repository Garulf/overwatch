package com.garulf.overwatch.home.band

import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class BandFocusFilterTest {
    private fun apply(progress: Float, rgb: FloatArray): FloatArray {
        val m = focusColorMatrix(progress).values
        return FloatArray(3) { row -> (0..2).sumOf { (m[row * 5 + it] * rgb[it]).toDouble() }.toFloat() }
    }

    @Test
    fun unfocusedArtIsUnchanged() {
        val rgb = floatArrayOf(0.8f, 0.4f, 0.1f)
        assertArrayEquals(rgb, apply(0f, rgb), 1e-5f)
    }

    @Test
    fun focusedArtIsDarkGreyUnderTheBlueTint() {
        val white = apply(1f, floatArrayOf(1f, 1f, 1f))
        assertArrayEquals(floatArrayOf(0f, 0.3f * 0x56 / 255f, 0.3f * 0xD6 / 255f), white, 1e-4f)
        val red = apply(1f, floatArrayOf(1f, 0f, 0f))
        val green = apply(1f, floatArrayOf(0f, 1f, 0f))
        assertEquals(red[2] / 0.2126f, green[2] / 0.7152f, 1e-4f)
    }

    @Test
    fun liveCategoriesAreGreen() {
        assertEquals(categoryColor("WATCHING NOW"), categoryColor("PLAYING NOW"))
        assertEquals(0xFF59BF40.toInt(), categoryColor("PLAYING NOW").toArgb())
        assertEquals(0xFF1A9FFF.toInt(), categoryColor("NEW VIDEO").toArgb())
    }

    @Test
    fun pausedIsOnlineBlueAndLastHereIsOfflineGrey() {
        assertEquals(0xFF4CB4FF.toInt(), categoryColor("PAUSED").toArgb())
        assertEquals(0xFF8B929A.toInt(), categoryColor("LAST HERE").toArgb())
    }
}
