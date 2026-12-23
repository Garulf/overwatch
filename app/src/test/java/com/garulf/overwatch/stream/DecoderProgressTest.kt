package com.garulf.overwatch.stream

import com.limelight.binding.video.DecoderProgress
import com.limelight.binding.video.DecoderProgress.Step
import org.junit.Assert.assertEquals
import org.junit.Test

class DecoderProgressTest {
    private val progress = DecoderProgress()
    private var now = 1_000L

    private fun submit(frames: Int, everyMs: Long = 16, decoded: Boolean = false): List<Step> =
        List(frames) {
            now += everyMs
            progress.frameSubmitted(now).also { if (decoded) progress.frameDecoded() }
        }.filter { it != Step.NONE }

    private fun submitUntilStep(): Step {
        repeat(1_000) { submit(1).firstOrNull()?.let { return it } }
        return Step.NONE
    }

    @Test
    fun `a working decoder is left alone`() {
        assertEquals(emptyList<Step>(), submit(frames = 10_000, decoded = true))
    }

    @Test
    fun `asks for a keyframe once frames have gone unanswered long enough`() {
        val first = now + 16
        assertEquals(Step.KEYFRAME, submitUntilStep())
        assertNear(DecoderProgress.STALLED_MS.toLong(), now - first, 16)
    }

    @Test
    fun `each stall that follows goes further and it ends by giving up`() {
        assertEquals(
            listOf(Step.KEYFRAME, Step.RESTART, Step.RESET, Step.GIVE_UP, Step.GIVE_UP),
            List(5) { submitUntilStep() },
        )
    }

    @Test
    fun `a few frames in between do not start over`() {
        submitUntilStep()
        submit(frames = DecoderProgress.HEALTHY_FRAMES - 1, decoded = true)
        assertEquals(Step.RESTART, submitUntilStep())
    }

    @Test
    fun `a decoder that recovered starts over with a keyframe`() {
        submitUntilStep()
        submitUntilStep()
        submit(frames = DecoderProgress.HEALTHY_FRAMES, decoded = true)
        assertEquals(Step.KEYFRAME, submitUntilStep())
    }

    @Test
    fun `a still picture is not a stall`() {
        submit(frames = 5)
        now += 60_000
        assertEquals(emptyList<Step>(), submit(frames = 1))
    }

    @Test
    fun `a slow stream with frames held back is not a stall`() {
        repeat(20) {
            assertEquals(emptyList<Step>(), submit(frames = 16, everyMs = 1_000))
            progress.frameDecoded()
        }
    }

    @Test
    fun `a burst of frames is given time to decode`() {
        assertEquals(emptyList<Step>(), submit(frames = DecoderProgress.STALLED_FRAMES * 3, everyMs = 1))
    }

    @Test
    fun `frames from before a restart do not count`() {
        submit(frames = 90)
        progress.forgetSubmitted()
        val restarted = now
        assertEquals(Step.KEYFRAME, submitUntilStep())
        assertNear(DecoderProgress.STALLED_MS.toLong(), now - restarted, 32)
    }

    private fun assertNear(expected: Long, actual: Long, within: Long) =
        assertEquals(expected.toDouble(), actual.toDouble(), within.toDouble())
}
