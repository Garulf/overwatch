package com.limelight.binding.video

import org.junit.Assert.assertEquals
import org.junit.Test

class DecoderStatsTest {
    @Test
    fun `decode time is averaged over the frames that were timed`() {
        val first = VideoStats().apply {
            totalFramesReceived = 60
            addDecodeTime(8)
            addDecodeTime(12)
        }
        val both = VideoStats().apply {
            add(first)
            add(VideoStats().apply { copy(first) })
        }
        assertEquals(10f, first.averageDecodeTimeMs(), 0.001f)
        assertEquals(10f, both.averageDecodeTimeMs(), 0.001f)
        first.clear()
        assertEquals(0f, first.averageDecodeTimeMs(), 0.001f)
    }

    @Test
    fun `counts released frames until the decoder reports shown ones`() {
        val shown = ShownFrames()
        assertEquals(60, shown.takeOr(60))
        repeat(57) { shown.frameShown() }
        assertEquals(57, shown.takeOr(60))
    }

    @Test
    fun `a decoder that reports is believed when nothing was shown`() {
        val shown = ShownFrames().apply { frameShown() }
        assertEquals(1, shown.takeOr(60))
        assertEquals(0, shown.takeOr(60))
    }
}
