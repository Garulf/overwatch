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
        var writes = 0
        var closes = 0

        override fun write(samples: ShortArray): Int {
            if (dead) return AudioTrack.ERROR_DEAD_OBJECT
            writes++
            return samples.size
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
    fun aDeadTrackIsReplaced() {
        assertTrue(output.open())
        output.write(samples, 0)
        opened.single().dead = true
        output.write(samples, 5)
        output.write(samples, 10)
        assertEquals(2, opened.size)
        assertEquals(1, opened[0].closes)
        assertEquals(1, opened[1].writes)
    }

    @Test
    fun replacingIsTriedAtMostOnceASecond() {
        output.open()
        opened.single().dead = true
        canOpen = false
        for (now in 0L until 3_000L step 5) output.write(samples, now)
        assertEquals(1 + 3, attempts)
        assertEquals(1, opened.single().closes)
        canOpen = true
        output.write(samples, 3_000)
        output.write(samples, 3_005)
        assertEquals(1, opened.last().writes)
    }

    @Test
    fun aStoppedStreamDoesNotOpenAnotherTrack() {
        output.open()
        opened.single().dead = true
        output.stopRecovering()
        output.write(samples, 0)
        assertEquals(1, attempts)
    }

    @Test
    fun aClosedOutputStaysClosed() {
        output.open()
        output.close()
        output.close()
        output.write(samples, 0)
        assertEquals(1, attempts)
        assertEquals(1, opened.single().closes)
    }

    @Test
    fun openingReportsWhenThereIsNoTrack() {
        canOpen = false
        assertFalse(output.open())
        output.write(samples, 0)
        assertEquals(1, attempts)
    }
}
