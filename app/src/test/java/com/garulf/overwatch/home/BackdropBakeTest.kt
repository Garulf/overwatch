package com.garulf.overwatch.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackdropBakeTest {
    private val width = 160
    private val height = 90
    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()
    private val deep = 0xFF0E141B.toInt()
    private val band = 0xFF121C27.toInt()

    private fun bake(color: Int) = bakeBackdrop(IntArray(width * height) { color }, width, height)

    private fun at(pixels: IntArray, x: Int, y: Int) = pixels[y * width + x]

    @Test
    fun topEdgeIsTheDimmedArtAtFullStrength() {
        val top = at(bake(white), 80, 0)
        assertEquals((255 * 0.5f).toInt().toFloat(), red(top).toFloat(), 3f)
    }

    @Test
    fun artFadesOutGoingDown() {
        val baked = bake(white)
        val rows = listOf(0, 15, 30, 45)
        val reds = rows.map { red(at(baked, 80, it)) }
        assertEquals(reds.sortedDescending(), reds)
        assertTrue(reds.first() > reds.last() + 60)
    }

    @Test
    fun artIsGoneBySixtyPercentOfTheHeight() {
        val fromWhite = bake(white)
        val fromBlack = bake(black)
        val row = (height * 0.6f).toInt()
        for (y in row until height) assertEquals(at(fromBlack, 0, y), at(fromWhite, 0, y))
        assertChannelsNear(deep, at(fromWhite, 0, row), tolerance = 2)
    }

    @Test
    fun lowerBandRunsFromDeepNavyToTheBandColour() {
        assertChannelsNear(band, at(bake(white), 0, height - 1), tolerance = 2)
    }

    @Test
    fun rowsAreUniformAcrossTheWidth() {
        val baked = bake(white)
        for (y in 0 until height) assertEquals(at(baked, 0, y), at(baked, width - 1, y))
    }

    @Test
    fun everyPixelIsOpaque() {
        bake(0x80FFFFFF.toInt()).forEach { assertEquals(0xFF, it ushr 24) }
    }

    private fun red(color: Int) = (color shr 16) and 0xFF

    private fun assertChannelsNear(expected: Int, actual: Int, tolerance: Int) {
        for (shift in intArrayOf(16, 8, 0)) {
            val e = (expected shr shift) and 0xFF
            val a = (actual shr shift) and 0xFF
            assertTrue("channel $shift: expected $e got $a", kotlin.math.abs(e - a) <= tolerance)
        }
    }
}
