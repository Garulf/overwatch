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
    fun soundThatPiledUpInAShortStallIsKept() {
        play(seconds = 1)
        val pileMs = 75 downTo 0 step 5
        assertEquals(emptyList<Int>(), pileMs.filter { policy.shouldSkip(it, nowMs) })
    }

    @Test
    fun soundKeptFromOneStallCoversTheNext() {
        val silences = silencesWithStalls(stallMs = 65, everyMs = 1_000, seconds = 60)
        assertEquals("silences at $silences", 1, silences.size)
    }

    @Test
    fun eightyMillisecondsIsAlwaysTooMuch() {
        assertFalse(policy.shouldSkip(75, 0))
        assertTrue(policy.shouldSkip(80, 5))
        assertTrue(policy.shouldSkip(85, 10))
        assertFalse(policy.shouldSkip(75, 15))
    }

    /** Plays a stream whose network stops at regular times and then delivers the held up packets at once. */
    private fun silencesWithStalls(stallMs: Int, everyMs: Int, seconds: Int): List<Long> {
        val packetMs = 5L
        val trackMs = 10L
        val arrivals = List(seconds * 1000 / packetMs.toInt()) { packet ->
            val sentMs = packet * packetMs
            val sinceStallMs = sentMs % everyMs
            if (sentMs >= everyMs && sinceStallMs < stallMs) sentMs - sinceStallMs + stallMs else sentMs
        }
        val silences = mutableListOf<Long>()
        var writeMs = 0L
        var soundEndsMs = trackMs
        arrivals.forEachIndexed { packet, arrivalMs ->
            writeMs = maxOf(writeMs, arrivalMs)
            val pending = arrivals.drop(packet + 1).takeWhile { it <= writeMs }.size
            if (policy.shouldSkip(pending * packetMs.toInt(), writeMs)) return@forEachIndexed
            if (soundEndsMs < writeMs) {
                silences += soundEndsMs
                soundEndsMs = writeMs
            }
            soundEndsMs += packetMs
            writeMs = maxOf(writeMs, soundEndsMs - trackMs)
        }
        return silences
    }
}
