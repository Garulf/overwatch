package com.garulf.overwatch.stream

import com.limelight.binding.video.LatencyHistogram
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LatencyHistogramTest {
    private val times = LatencyHistogram()

    @Test
    fun `reads percentiles from the recorded times`() {
        (1L..100L).shuffled().forEach(times::record)
        assertEquals(50, times.percentile(50))
        assertEquals(95, times.percentile(95))
        assertEquals(99, times.percentile(99))
        assertEquals("p50/p95/p99: 50/95/99 ms", times.summary())
    }

    @Test
    fun `one slow frame shows in the highest percentile only`() {
        repeat(59) { times.record(8) }
        times.record(90)
        assertEquals(8, times.percentile(95))
        assertEquals(90, times.percentile(99))
    }

    @Test
    fun `times off the scale count as the longest or shortest`() {
        times.record(5_000)
        assertEquals("p50/p95/p99: 250+/250+/250+ ms", times.summary())
        times.clear()
        times.record(-3)
        assertEquals(0, times.percentile(99))
        assertFalse(times.isEmpty)
    }

    @Test
    fun `adds up windows and clears`() {
        val other = LatencyHistogram().apply { repeat(3) { record(20) } }
        times.record(10)
        times.add(other)
        assertEquals(20, times.percentile(50))
        assertEquals(10, times.percentile(25))
        times.clear()
        assertTrue(times.isEmpty)
        assertEquals(0, times.percentile(50))
        assertEquals(20, other.percentile(50))
    }
}
