package com.garulf.overwatch.stream

import android.media.AudioTrack
import com.limelight.binding.audio.RecoveringTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecoveringTrackTest {
    private class FakeTrack : RecoveringTrack.Track {
        var dead = false
        var result: Int? = null
        var starvationCount = 0
        var increases = 0
        var writes = 0
        var closes = 0

        override fun write(samples: ShortArray, count: Int): Int {
            if (dead) return AudioTrack.ERROR_DEAD_OBJECT
            writes++
            return result ?: count
        }

        override fun underruns() = starvationCount

        override fun addPacketOfBuffering() {
            increases++
        }

        override fun close() {
            closes++
        }
    }

    private val samples = ShortArray(480)
    private val opened = mutableListOf<FakeTrack>()
    private var attempts = 0
    private var canOpen = true
    private val output = RecoveringTrack {
        attempts++
        if (canOpen) FakeTrack().also { opened += it } else null
    }

    @Test
    fun repeatedUnderrunsAddAtMostOnePacketPerTrack() {
        output.open()
        val track = opened.single()
        output.write(samples, samples.size, 0)
        track.starvationCount = 4
        output.write(samples, samples.size, 500)
        output.write(samples, samples.size, 1000)
        track.starvationCount++
        output.write(samples, samples.size, 1500)
        assertEquals(0, track.increases)
        repeat(4) {
            track.starvationCount++
            output.write(samples, samples.size, 2000L + 500 * it)
        }
        assertEquals(1, track.increases)
        assertTrue(output.stats().contains("underruns: 9"))
        track.dead = true
        output.write(samples, samples.size, 4000)
        val replacement = opened.last()
        replacement.starvationCount++
        output.write(samples, samples.size, 4500)
        assertEquals(0, replacement.increases)
        replacement.starvationCount++
        output.write(samples, samples.size, 5000)
        assertEquals(1, replacement.increases)
    }

    @Test
    fun countsShortWritesAndReplacesATrackThatStopsMakingProgress() {
        output.open()
        val track = opened.single()
        track.result = 12
        output.write(samples, samples.size, 0)
        track.result = AudioTrack.ERROR_INVALID_OPERATION
        output.write(samples, samples.size, 5)
        track.result = null
        output.write(samples, samples.size, 10)
        track.result = AudioTrack.ERROR_INVALID_OPERATION
        output.write(samples, samples.size, 15)
        output.write(samples, samples.size, 20)
        assertEquals(1, attempts)
        output.write(samples, samples.size, 25)
        assertEquals(2, attempts)
        assertTrue(output.stats().contains("short writes: 1"))
        assertTrue(output.stats().contains("errors: 4"))
    }

    @Test
    fun aDeadTrackIsReplaced() {
        assertTrue(output.open())
        output.write(samples, samples.size, 0)
        opened.single().dead = true
        output.write(samples, samples.size, 5)
        output.write(samples, samples.size, 10)
        assertEquals(2, opened.size)
        assertEquals(1, opened[0].closes)
        assertEquals(1, opened[1].writes)
    }

    @Test
    fun replacingIsTriedAtMostOnceASecond() {
        output.open()
        opened.single().dead = true
        canOpen = false
        for (now in 0L until 3_000L step 5) output.write(samples, samples.size, now)
        assertEquals(1 + 3, attempts)
        assertEquals(1, opened.single().closes)
        canOpen = true
        output.write(samples, samples.size, 3_000)
        output.write(samples, samples.size, 3_005)
        assertEquals(1, opened.last().writes)
    }

    @Test
    fun aStoppedStreamDoesNotOpenAnotherTrack() {
        output.open()
        opened.single().dead = true
        output.stopRecovering()
        output.write(samples, samples.size, 0)
        assertEquals(1, attempts)
    }

    @Test
    fun aClosedOutputStaysClosed() {
        output.open()
        output.close()
        output.close()
        output.write(samples, samples.size, 0)
        assertEquals(1, attempts)
        assertEquals(1, opened.single().closes)
    }

    @Test
    fun openingReportsWhenThereIsNoTrack() {
        canOpen = false
        assertFalse(output.open())
        output.write(samples, samples.size, 0)
        assertEquals(1, attempts)
    }
}
