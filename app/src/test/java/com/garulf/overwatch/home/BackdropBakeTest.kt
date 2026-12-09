package com.garulf.overwatch.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackdropBakeTest {
    private val width = 160
    private val height = 90
    private val white = 0xFFFFFFFF.toInt()
    private val slate = 0xFF172636.toInt()
    private val red = 0xFFFF0000.toInt()
    private val noGlow = 0x00000000

    private fun bake(color: Int, glow: Int) = bakeBackdrop(IntArray(width * height) { color }, width, height, glow)

    private fun at(pixels: IntArray, x: Int, y: Int) = pixels[y * width + x]

    @Test
    fun topIsDimmedArtUnderALightSlateWash() {
        val baked = bake(white, noGlow)
        val wash = 0.15f + 0.35f * ((0.5f / height) / 0.6f)
        val expectedRed = 255 * 0.35f * (1 - wash) + 0x17 * wash
        assertEquals(expectedRed, red(at(baked, width - 1, 0)).toFloat(), 1f)
    }

    @Test
    fun bottomRowIsSolidSlate() {
        val baked = bake(white, noGlow)
        for (x in 0 until width) assertChannelsNear(slate, at(baked, x, height - 1), tolerance = 2)
    }

    @Test
    fun glowTintsItsEllipseAndNothingElse() {
        val plain = bake(white, noGlow)
        val glowing = bake(white, red)
        val centreX = (0.15625f * width).toInt()
        val centreY = (0.5278f * height).toInt()

        assertTrue(red(at(glowing, centreX, centreY)) > red(at(plain, centreX, centreY)) + 40)
        assertEquals(at(plain, width - 1, centreY), at(glowing, width - 1, centreY))
        assertEquals(at(plain, centreX, 10), at(glowing, centreX, 10))
    }

    @Test
    fun everyPixelIsOpaque() {
        bake(0x80FFFFFF.toInt(), red).forEach { assertEquals(0xFF, it ushr 24) }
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
