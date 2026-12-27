package com.limelight.binding.video

import org.junit.Assert.assertEquals
import org.junit.Test

private const val MS = 1_000_000L
private const val REPORT_DELAY = 110 * MS

class ScreenTimesTest {
    private val times = ScreenTimes()

    private fun shown(frameUs: Long, shownNanos: Long, nowNanos: Long = shownNanos + REPORT_DELAY) = times.shownAfterMs(frameUs, shownNanos, nowNanos)

    @Test
    fun `measures from the decoder to the screen`() {
        times.frameReady(1, 1_000 * MS)
        times.frameReady(2, 1_016 * MS)
        assertEquals(24L, shown(1, 1_024 * MS))
        assertEquals(41L, shown(2, 1_057 * MS))
    }

    @Test
    fun `a time that Android only repeats is not a measurement`() {
        times.frameReady(1, 1_000 * MS)
        assertEquals(ScreenTimes.UNKNOWN, shown(1, 1_000 * MS, nowNanos = 1_001 * MS))
        assertEquals(ScreenTimes.UNKNOWN, shown(1, 1_017 * MS, nowNanos = 1_001 * MS))
    }

    @Test
    fun `a frame that is unknown or long gone is not a measurement`() {
        assertEquals(ScreenTimes.UNKNOWN, shown(7, 1_000 * MS))
        for (frame in 1L..ScreenTimes.REMEMBERED + 1L) times.frameReady(frame, frame * MS)
        assertEquals(ScreenTimes.UNKNOWN, shown(1, 20 * MS))
        assertEquals(18L, shown(2, 20 * MS))
    }

    @Test
    fun `reports can wait for a second at 120 fps`() {
        for (frame in 1L..120L) times.frameReady(frame, frame * 8 * MS)
        for (frame in 1L..120L) assertEquals(20L, shown(frame, (frame * 8 + 20) * MS))
    }
}
