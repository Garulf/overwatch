package com.garulf.overwatch.stream

import com.limelight.binding.video.FrameTiming
import com.limelight.binding.video.ReadyTimes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MS = 1_000_000L
private const val PERIOD = 16_683_350L
private const val TAKEN = 5_000_000_000L
private const val HALF_SECOND = 500 * MS

class FrameTimingTest {
    @Test
    fun `measures the time until the display takes each frame`() {
        val timing = timing(List(30) { 6 * MS })
        assertEquals(6 * MS, timing.averageWaitNanos)
        assertEquals(6 * MS, timing.leadNanos)
        assertEquals(0, timing.spreadNanos)
        assertEquals(30, timing.frames)
        assertEquals(PERIOD, timing.periodNanos)
    }

    @Test
    fun `frames that were just too late have a negative lead`() {
        assertEquals(-MS, timing(List(30) { -MS }).leadNanos)
    }

    @Test
    fun `frames on both sides of the deadline stay together`() {
        val timing = timing(List(20) { (it % 5 - 2) * MS }, windowNanos = 2 * HALF_SECOND)
        assertEquals(-2 * MS, timing.leadNanos)
        assertEquals(4 * MS, timing.spreadNanos)
        assertTrue(timing.isSteady)
    }

    @Test
    fun `one stray frame moves neither edge`() {
        val timing = timing(List(29) { 3 * MS } + 12 * MS)
        assertEquals(3 * MS, timing.leadNanos)
        assertEquals(0, timing.spreadNanos)
    }

    @Test
    fun `asks for extra room when every refresh has a frame`() {
        val slack = List(30) { (4 + it % 5) * MS }
        assertEquals(3 * MS, timing(slack).leadNanos)
        assertEquals(4 * MS, timing(slack, windowNanos = 2 * HALF_SECOND).leadNanos)
    }

    @Test
    fun `frames that come at any time are not steady`() {
        assertFalse(timing(List(30) { it * PERIOD / 30 }).isSteady)
    }

    @Test
    fun `ready times are taken once and stop at the limit`() {
        val times = ReadyTimes()
        repeat(ReadyTimes.LIMIT + 10) { times.add(it.toLong()) }
        assertEquals(ReadyTimes.LIMIT, times.take().size)
        assertEquals(0, times.take().size)
    }

    private fun timing(slackNanos: List<Long>, windowNanos: Long = HALF_SECOND): FrameTiming {
        val ready = slackNanos.mapIndexed { frame, slack -> TAKEN - frame * PERIOD - slack }
        return FrameTiming.of(ready.toLongArray(), TAKEN, PERIOD, windowNanos)
    }
}
