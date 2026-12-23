package com.garulf.overwatch.stream

import com.limelight.binding.video.PacedFrames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class PacedFramesTest {
    private val frames = PacedFrames()

    @Test
    fun `hands back the oldest frame once there is no room for it`() {
        assertNull(frames.add(1, 10))
        assertNull(frames.add(2, 20))
        assertEquals(1, frames.add(3, 30).buffer)
        assertEquals(2, frames.poll().buffer)
        assertEquals(30L, frames.poll().readyNanos)
        assertNull(frames.poll())
    }

    @Test(timeout = 5_000)
    fun `adding does not wait when the display just emptied a full queue`() {
        frames.add(1, 0)
        frames.add(2, 0)
        frames.poll()
        frames.poll()
        assertNull(frames.add(3, 0))
        assertEquals(3, frames.poll().buffer)
    }

    @Test
    fun `clearing forgets buffers of a restarted decoder`() {
        frames.add(1, 0)
        frames.add(2, 0)
        frames.clear()
        assertNull(frames.add(3, 0))
        assertEquals(3, frames.poll().buffer)
    }

    @Test
    fun `every buffer is released once while the display races the decoder`() {
        val count = 50_000
        val dropped = mutableListOf<Int>()
        val shown = mutableListOf<Int>()
        val start = CountDownLatch(1)
        val finished = AtomicBoolean()
        val decoder = thread(isDaemon = true) {
            start.await()
            repeat(count) { buffer -> frames.add(buffer, 0)?.let { dropped += it.buffer } }
            finished.set(true)
        }
        val display = thread(isDaemon = true) {
            start.await()
            while (true) {
                val last = finished.get()
                val frame = frames.poll()
                if (frame != null) shown += frame.buffer else if (last) break
            }
        }
        start.countDown()
        listOf(decoder, display).forEach { it.join(TimeUnit.SECONDS.toMillis(20)) }
        assertTrue("decoder got stuck", !decoder.isAlive)
        assertTrue("display got stuck", !display.isAlive)
        assertEquals((0 until count).toList(), (dropped + shown).sorted())
        assertEquals(shown.sorted(), shown)
    }
}
