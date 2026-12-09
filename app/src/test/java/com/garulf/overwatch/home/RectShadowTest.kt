package com.garulf.overwatch.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RectShadowTest {
    private val tolerance = 0.001f

    @Test
    fun sigmaMatchesTheBlurMaskFilterConversion() {
        assertEquals(0.5f + 0.57735f * 40f, blurSigma(40f), tolerance)
        assertEquals(0f, blurSigma(0f), tolerance)
    }

    @Test
    fun outerAndCoreSitOneReachEitherSideOfTheShape() {
        val slices = shadowSlices(Size(200f, 100f), blurRadius = 10f, spread = 0f, offset = Offset.Zero)
        val reach = 3 * blurSigma(10f)

        assertEquals(reach, slices.reach, tolerance)
        assertRectEquals(Rect(0f, 0f, 200f, 100f), slices.shape)
        assertRectEquals(Rect(-19f, -19f, 219f, 119f), slices.outer)
        assertRectEquals(Rect(19f, 19f, 181f, 81f), slices.core)
        assertEquals(19f, slices.cornerDistance, tolerance)
    }

    @Test
    fun sliceEdgesLandOnWholePixels() {
        val slices = shadowSlices(Size(333.3f, 181.7f), blurRadius = 20f, spread = 1.5f, offset = Offset(0.4f, 9f))

        listOf(slices.outer, slices.core).forEach { rect ->
            listOf(rect.left, rect.top, rect.right, rect.bottom).forEach {
                assertEquals(it, Math.round(it).toFloat(), 0f)
            }
        }
        assertTrue(slices.outer.contains(slices.shape.inflate(slices.reach).center))
        assertTrue(slices.outer.left <= slices.shape.left - slices.reach)
        assertTrue(slices.outer.right >= slices.shape.right + slices.reach)
    }

    @Test
    fun spreadGrowsAndOffsetMovesTheShadow() {
        val slices = shadowSlices(Size(200f, 100f), blurRadius = 0f, spread = 3f, offset = Offset(0f, 9f))

        assertRectEquals(Rect(-3f, 6f, 203f, 112f), slices.shape)
        assertRectEquals(slices.shape, slices.outer)
        assertRectEquals(slices.shape, slices.core)
    }

    @Test
    fun blurWiderThanTheShapeCollapsesTheCoreToItsCentre() {
        val slices = shadowSlices(Size(20f, 10f), blurRadius = 40f, spread = 0f, offset = Offset.Zero)

        assertRectEquals(Rect(10f, 5f, 10f, 5f), slices.core)
        assertEquals(5f, slices.cornerDistance, tolerance)
    }

    @Test
    fun edgeAlphaFollowsTheGaussianFalloff() {
        val sigma = 8f
        assertEquals(0.5f, edgeAlpha(0f, sigma), tolerance)
        assertEquals(0.8413f, edgeAlpha(sigma, sigma), tolerance)
        assertTrue(edgeAlpha(-3 * sigma, sigma) < 0.002f)
        assertTrue(edgeAlpha(3 * sigma, sigma) > 0.998f)
        val samples = (-30..30).map { edgeAlpha(it.toFloat(), sigma) }
        assertEquals(samples.sorted(), samples)
    }

    @Test
    fun edgeAlphaIsAHardStepWithoutBlur() {
        assertEquals(0f, edgeAlpha(-0.1f, 0f), tolerance)
        assertEquals(1f, edgeAlpha(0f, 0f), tolerance)
    }

    private fun assertRectEquals(expected: Rect, actual: Rect) {
        assertEquals("left", expected.left, actual.left, tolerance)
        assertEquals("top", expected.top, actual.top, tolerance)
        assertEquals("right", expected.right, actual.right, tolerance)
        assertEquals("bottom", expected.bottom, actual.bottom, tolerance)
    }
}
