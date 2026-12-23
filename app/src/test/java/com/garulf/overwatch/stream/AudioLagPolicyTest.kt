package com.garulf.overwatch.stream

import com.limelight.binding.audio.AudioLagPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioLagPolicyTest {
    private val policy = AudioLagPolicy()
    private var nowMs = 0L
    private var backlogMs = 0
    private val skips = mutableListOf<Long>()

    private fun play(seconds: Int, packetMs: Int = 5, jitterMs: (packet: Int) -> Int = { 0 }) {
        repeat(seconds * 1000 / packetMs) { packet ->
            if (policy.shouldSkip(backlogMs + jitterMs(packet), nowMs)) {
                skips += nowMs
                backlogMs = maxOf(0, backlogMs - packetMs)
            }
            nowMs += packetMs
        }
    }

    @Test
    fun steadySoundIsLeftAlone() {
        backlogMs = 20
        play(seconds = 60)
        assertEquals(emptyList<Long>(), skips)
    }

    @Test
    fun delayLeftByABurstShrinksOnePacketAtATime() {
        play(seconds = 3)
        backlogMs = 35
        play(seconds = 20)
        assertEquals(20, backlogMs)
        assertEquals(3, skips.size)
        assertTrue(skips.zipWithNext().all { (first, second) -> second - first >= 2_000 })
    }

    @Test
    fun delayShrinksWithLongerPacketsToo() {
        backlogMs = 30
        play(seconds = 20, packetMs = 10)
        assertEquals(20, backlogMs)
        assertEquals(1, skips.size)
    }

    @Test
    fun jitterThatStillDrainsIsLeftAlone() {
        play(seconds = 60) { packet -> if (packet % 300 == 0) 0 else 35 }
        assertEquals(emptyList<Long>(), skips)
    }

    @Test
    fun jitterOnTopOfADelayDoesNotHideIt() {
        backlogMs = 30
        play(seconds = 20) { packet -> packet % 2 * 5 }
        assertEquals(20, backlogMs)
    }

    @Test
    fun aPcClockThatRunsFastNeverBuildsUpDelay() {
        repeat(60) {
            backlogMs += 5
            play(seconds = 10)
            assertTrue("$backlogMs ms behind", backlogMs <= 20)
        }
        assertEquals(56, skips.size)
    }

    @Test
    fun aBurstAfterASilentGapIsNotALastingDelay() {
        play(seconds = 2)
        assertFalse(policy.shouldSkip(0, nowMs))
        nowMs += 3_000
        assertFalse(policy.shouldSkip(30, nowMs))
    }

    @Test
    fun fortyMillisecondsIsAlwaysTooMuch() {
        assertFalse(policy.shouldSkip(35, 0))
        assertTrue(policy.shouldSkip(40, 5))
        assertTrue(policy.shouldSkip(45, 10))
        assertFalse(policy.shouldSkip(35, 15))
    }
}
