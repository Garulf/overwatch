package com.garulf.overwatch.home

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BlurTest {
    private val black = 0xFF000000.toInt()
    private val white = 0xFFFFFFFF.toInt()

    @Test
    fun uniformImageUnchanged() {
        val color = 0xFF336699.toInt()
        val pixels = IntArray(12 * 7) { color }
        assertArrayEquals(pixels, boxBlur(pixels, 12, 7, radius = 3))
    }

    @Test
    fun singleWhitePixelSpreads() {
        val size = 9
        val pixels = IntArray(size * size) { black }
        pixels[4 * size + 4] = white

        val out = boxBlur(pixels, size, size, radius = 1, passes = 1)

        for (y in 3..5) {
            for (x in 3..5) assertChannelsNear(0xFF1C1C1C.toInt(), out[y * size + x])
        }
        listOf(0, size - 1, size * (size - 1), size * size - 1).forEach { corner ->
            assertEquals(black, out[corner])
        }
    }

    @Test
    fun alphaPreserved() {
        val pixels = IntArray(5 * 5) { i -> if (i % 2 == 0) 0x80FF0000.toInt() else 0x4000FF00 }
        val out = boxBlur(pixels, 5, 5, radius = 2)
        pixels.indices.forEach { i -> assertEquals(pixels[i] ushr 24, out[i] ushr 24) }
    }

    private fun assertChannelsNear(expected: Int, actual: Int) {
        listOf(24, 16, 8, 0).forEach { shift ->
            val e = (expected shr shift) and 0xFF
            val a = (actual shr shift) and 0xFF
            assertTrue("channel at shift $shift: expected $e, got $a", abs(e - a) <= 1)
        }
    }
}
