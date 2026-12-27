package com.garulf.overwatch.stream

import com.limelight.binding.video.Refresh
import com.limelight.binding.video.RefreshSlots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

private const val MS = 1_000_000L
private const val PERIOD = 16_683_350L
private const val DEADLINE_TO_SHOWN = 11 * MS
private const val HANDOVER = 1 * MS

class RefreshSlotsTest {
    private val slots = RefreshSlots(60)

    private fun refreshAt(number: Long) = Refresh(number * PERIOD, number * PERIOD + DEADLINE_TO_SHOWN, PERIOD)

    private fun release(refresh: Long, beforeDeadlineMs: Long) = (refresh * PERIOD - beforeDeadlineMs * MS).let { it to slots.timestampFor(it, refreshAt(100)) }

    private fun assertDueAtOnce(released: Pair<Long, Long>) = assertEquals(released.first, released.second)

    private fun assertDueAt(refresh: Long, released: Pair<Long, Long>) {
        val shown = refresh * PERIOD + DEADLINE_TO_SHOWN
        assertTrue("due too late", released.second < shown)
        assertTrue("due a refresh too early", released.second >= shown - PERIOD)
    }

    @Test
    fun `frames with a refresh of their own are due at once`() {
        for (refresh in 101L..130L) assertDueAtOnce(release(refresh, beforeDeadlineMs = refresh % 16))
    }

    @Test
    fun `the second frame within a refresh is due at the next`() {
        assertDueAtOnce(release(101, beforeDeadlineMs = 14))
        assertDueAt(102, release(101, beforeDeadlineMs = 2))
    }

    @Test
    fun `an empty refresh catches up`() {
        release(101, beforeDeadlineMs = 14)
        release(101, beforeDeadlineMs = 2)
        assertDueAtOnce(release(103, beforeDeadlineMs = 8))
    }

    @Test
    fun `a third frame replaces the one that is waiting`() {
        release(101, beforeDeadlineMs = 14)
        release(101, beforeDeadlineMs = 8)
        assertDueAt(102, release(101, beforeDeadlineMs = 2))
    }

    @Test
    fun `without an empty refresh one frame is given up after a while`() {
        release(101, beforeDeadlineMs = 14)
        for (refresh in 101L..108L) assertDueAt(refresh + 1, release(refresh, beforeDeadlineMs = 6))
        for (refresh in 109L..130L) assertDueAtOnce(release(refresh, beforeDeadlineMs = 6))
    }

    @Test
    fun `nothing is held without a recent refresh`() {
        assertEquals(5L, slots.timestampFor(5, null))
        assertEquals(6L, slots.timestampFor(6, null))
        assertDueAtOnce(release(400, beforeDeadlineMs = 14))
        assertDueAtOnce(release(400, beforeDeadlineMs = 2))
    }

    @Test
    fun `nothing is held when the stream is faster than the display`() {
        val fast = RefreshSlots(120)
        for (i in 0L..20L) {
            val now = 101 * PERIOD + i * PERIOD / 2
            assertEquals(now, fast.timestampFor(now, refreshAt(100)))
        }
    }

    @Test
    fun `jitter no longer costs every seventh frame`() {
        val ready = unevenFrames()
        val before = framesShown(ready) { it }
        val after = framesShown(ready) { slots.timestampFor(it, refreshAt(it / PERIOD / 30 * 30)) }
        assertTrue("$before of ${ready.size} shown before", before < ready.size * 0.88)
        assertTrue("$after of ${ready.size} shown", after > ready.size * 0.97)
    }

    /** 60 fps for two minutes with as much jitter as it takes to drop the 15% seen on a TV. */
    private fun unevenFrames(): List<Long> {
        val random = Random(1)
        return List(7200) { frame -> (frame * 1000.0 / 60 + random.nextGaussian() * 3 + frame % 2 * 4 + 100) * MS }
            .map { it.toLong() }
            .sorted()
    }

    /** Android takes all frames that are due at a refresh and shows the newest. */
    private fun framesShown(ready: List<Long>, timestampFor: (Long) -> Long): Int {
        val due = ArrayDeque(ready.map { (it + HANDOVER) to timestampFor(it) })
        var shown = 0
        var refresh = 1L
        while (due.isNotEmpty()) {
            val deadline = refresh++ * PERIOD
            var taken = 0
            while (due.isNotEmpty() && due.first().first <= deadline && due.first().second < deadline + DEADLINE_TO_SHOWN) {
                due.removeFirst()
                taken++
            }
            if (taken > 0) shown++
        }
        return shown
    }
}
