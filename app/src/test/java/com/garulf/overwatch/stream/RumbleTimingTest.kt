package com.garulf.overwatch.stream

import org.junit.Assert.assertEquals
import org.junit.Test

class RumbleTimingTest {
    private val felt = mutableListOf<Triple<Long, Int, RumbleLevel>>()
    private val timers = mutableListOf<Pair<Long, () -> Unit>>()
    private var nowMs = 1_000L
    private val timing = RumbleTiming(
        vibrate = { slot, level -> felt += Triple(nowMs, slot, level) },
        after = { delayMs, block -> timers += nowMs + delayMs to block },
        now = { nowMs },
    )
    private val weak = RumbleLevel(10, 0)
    private val strong = RumbleLevel(200, 90)

    @Test
    fun `a change goes out at once while the controllers are quiet`() {
        timing.submit(0, weak)
        assertEquals(listOf(Triple(1_000L, 0, weak)), felt)
    }

    @Test
    fun `a change waits for the next report while a stick moves`() {
        report()
        advance(4)
        timing.submit(0, weak)
        assertEquals(0, felt.size)
        advance(4)
        report()
        assertEquals(listOf(Triple(1_008L, 0, weak)), felt)
    }

    @Test
    fun `a report that was delivered late is not used`() {
        report()
        timing.submit(0, weak)
        advance(8)
        report(ageMs = 6)
        assertEquals(0, felt.size)
        advance(8)
        report()
        assertEquals(listOf(Triple(1_016L, 0, weak)), felt)
    }

    @Test
    fun `only the newest waiting level is felt`() {
        report()
        timing.submit(0, weak)
        timing.submit(0, strong)
        advance(8)
        report()
        advance(200)
        assertEquals(listOf(Triple(1_008L, 0, strong)), felt)
    }

    @Test
    fun `each report lets one controller change`() {
        report()
        timing.submit(0, weak)
        timing.submit(1, strong)
        advance(8)
        report()
        advance(8)
        report()
        assertEquals(listOf(Triple(1_008L, 0, weak), Triple(1_016L, 1, strong)), felt)
    }

    @Test
    fun `a change goes out when the stick stops moving`() {
        report()
        timing.submit(0, weak)
        advance(25)
        assertEquals(listOf(Triple(1_025L, 0, weak)), felt)
    }

    @Test
    fun `a change never waits much longer than a tenth of a second`() {
        report()
        timing.submit(0, weak)
        repeat(20) {
            advance(5)
            report(ageMs = 10)
        }
        assertEquals(listOf(Triple(1_100L, 0, weak)), felt)
    }

    @Test
    fun `clearing reports the controllers that were still waiting`() {
        report()
        timing.submit(0, weak)
        assertEquals(setOf(0), timing.clear())
        advance(200)
        assertEquals(0, felt.size)
    }

    private fun report(ageMs: Long = 0) = timing.inputArrived(nowMs - ageMs)

    private fun advance(byMs: Long) {
        val end = nowMs + byMs
        while (true) {
            val next = timers.filter { it.first <= end }.minByOrNull { it.first } ?: break
            timers.remove(next)
            nowMs = next.first
            next.second()
        }
        nowMs = end
    }
}
