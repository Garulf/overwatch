package com.garulf.overwatch.stream

import org.junit.Assert.assertEquals
import org.junit.Test

class PickModeTest {
    @Test
    fun `keeps a mode that already fits`() {
        assertPicked(60f, current = 60f, fps = 60)
        assertPicked(59.94f, current = 59.94f, fps = 60)
        assertPicked(119.88f, current = 119.88f, fps = 60)
        assertPicked(60f, current = 60f, fps = 30)
        assertPicked(59.94f, current = 59.94f, fps = 30)
    }

    @Test
    fun `leaves a mode that does not fit for the closest one`() {
        assertPicked(60f, current = 50f, fps = 60, available = listOf(23.976f, 24f, 25f, 29.97f, 30f, 50f, 59.94f, 60f))
        assertPicked(59.94f, current = 50f, fps = 60, available = listOf(50f, 59.94f))
    }

    @Test
    fun `prefers the highest rate among equally close ones`() {
        assertPicked(120f, current = 50f, fps = 60, available = listOf(50f, 60.000004f, 119.88f, 120f))
        assertPicked(60f, current = 50f, fps = 30, available = listOf(30f, 50f, 60f))
        assertPicked(59.94f, current = 50f, fps = 30, available = listOf(29.97f, 50f, 59.94f))
    }

    @Test
    fun `never picks a mode slower than the stream`() {
        assertPicked(50f, current = 50f, fps = 60, available = listOf(24f, 30f, 50f))
    }

    private fun assertPicked(expected: Float, current: Float, fps: Int, available: List<Float> = EVERY_RATE) {
        val modes = available.mapIndexed { index, rate -> RefreshMode(index + 1, rate) }
        assertEquals(expected, pickMode(modes.first { it.refreshRate == current }, modes, fps).refreshRate)
    }

    private companion object {
        val EVERY_RATE = listOf(23.976f, 24f, 25f, 29.97f, 30f, 50f, 59.94f, 60f, 119.88f, 120f)
    }
}
