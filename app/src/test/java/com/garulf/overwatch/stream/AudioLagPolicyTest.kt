package com.garulf.overwatch.stream

import com.limelight.binding.audio.AudioLagPolicy
import com.limelight.binding.audio.AudioLagPolicy.Playback
import com.limelight.binding.audio.SpeedChanger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val PACKET_MS = 5
private const val TRACK_MS = 10.0

class AudioLagPolicyTest {
    private val policy = AudioLagPolicy()
    private var nowMs = 0L
    private var backlogMs = 0.0
    private var skips = 0
    private var fasterMs = 0

    private fun play(seconds: Int, packetMs: Int = PACKET_MS, jitterMs: (packet: Int) -> Int = { 0 }) {
        repeat(seconds * 1000 / packetMs) { packet ->
            when (policy.next(backlogMs.toInt() / packetMs * packetMs + jitterMs(packet), nowMs)) {
                Playback.SKIP -> {
                    skips++
                    backlogMs -= packetMs
                }
                Playback.FASTER -> {
                    fasterMs += packetMs
                    backlogMs -= packetMs * (1 - 1 / SpeedChanger.FASTER)
                }
                Playback.NORMAL -> Unit
            }
            nowMs += packetMs
        }
    }

    private fun assertLeftAlone() {
        assertEquals(0, skips)
        assertEquals(0, fasterMs)
    }

    @Test
    fun steadySoundIsLeftAlone() {
        backlogMs = 20.0
        play(seconds = 60)
        assertLeftAlone()
    }

    @Test
    fun delayLeftByAStallIsGoneInSixSecondsWithoutACut() {
        play(seconds = 3)
        backlogMs = 75.0
        play(seconds = 7)
        assertEquals(20.0, backlogMs, 5.0)
        assertEquals(0, skips)
        val caughtUp = fasterMs
        play(seconds = 20)
        assertEquals("keeps its normal speed afterwards", caughtUp, fasterMs)
    }

    @Test
    fun delayShrinksWithLongerPacketsToo() {
        backlogMs = 70.0
        play(seconds = 10, packetMs = 10)
        assertEquals(20.0, backlogMs, 10.0)
        assertEquals(0, skips)
    }

    @Test
    fun jitterThatStillDrainsIsLeftAlone() {
        play(seconds = 60) { packet -> if (packet % 300 == 0) 0 else 35 }
        assertLeftAlone()
    }

    @Test
    fun jitterOnTopOfADelayDoesNotHideIt() {
        backlogMs = 40.0
        play(seconds = 20) { packet -> packet % 2 * 5 }
        assertEquals(20.0, backlogMs, 5.0)
    }

    @Test
    fun aPcClockThatRunsFastNeverBuildsUpDelay() {
        repeat(60) {
            backlogMs += 5
            play(seconds = 10)
            assertTrue("$backlogMs ms behind", backlogMs <= 26)
        }
        assertEquals(0, skips)
    }

    @Test
    fun aBurstAfterASilentGapIsNotALastingDelay() {
        play(seconds = 1)
        nowMs += 3_000
        assertEquals(Playback.NORMAL, policy.next(30, nowMs))
    }

    @Test
    fun soundThatPiledUpInAShortStallIsKept() {
        play(seconds = 1)
        val pileMs = 75 downTo 0 step 5
        assertEquals(emptyList<Int>(), pileMs.filter { policy.next(it, nowMs) != Playback.NORMAL })
    }

    @Test
    fun soundKeptFromOneStallCoversTheNext() {
        val silences = silencesWithStalls(stallMs = 65, everyMs = 1_000, seconds = 60)
        assertEquals("silences at $silences", 1, silences.size)
    }

    @Test
    fun stallsEveryFewSecondsAreRemembered() {
        val silences = silencesWithStalls(stallMs = 65, everyMs = 6_000, seconds = 120)
        assertTrue("silences at $silences", silences.size <= 2)
    }

    @Test
    fun eightyMillisecondsIsAlwaysTooMuch() {
        assertEquals(Playback.NORMAL, policy.next(75, 0))
        assertEquals(Playback.SKIP, policy.next(80, 5))
        assertEquals(Playback.SKIP, policy.next(85, 10))
        assertEquals(Playback.NORMAL, policy.next(75, 15))
    }

    /** Plays a stream whose network stops at regular times and then delivers the held up packets at once. */
    private fun silencesWithStalls(stallMs: Int, everyMs: Int, seconds: Int): List<Long> {
        val arrivals = List(seconds * 1000 / PACKET_MS) { packet ->
            val sentMs = packet * PACKET_MS
            val sinceStallMs = sentMs % everyMs
            if (sentMs >= everyMs && sinceStallMs < stallMs) sentMs - sinceStallMs + stallMs else sentMs
        }
        val silences = mutableListOf<Long>()
        var writeMs = 0.0
        var soundEndsMs = TRACK_MS
        arrivals.forEachIndexed { packet, arrivalMs ->
            writeMs = maxOf(writeMs, arrivalMs.toDouble())
            val pending = arrivals.drop(packet + 1).takeWhile { it <= writeMs }.size
            val playback = policy.next(pending * PACKET_MS, writeMs.toLong())
            if (playback == Playback.SKIP) return@forEachIndexed
            if (soundEndsMs < writeMs) {
                silences += soundEndsMs.toLong()
                soundEndsMs = writeMs
            }
            soundEndsMs += if (playback == Playback.FASTER) PACKET_MS / SpeedChanger.FASTER else PACKET_MS.toDouble()
            writeMs = maxOf(writeMs, soundEndsMs - TRACK_MS)
        }
        return silences
    }
}
