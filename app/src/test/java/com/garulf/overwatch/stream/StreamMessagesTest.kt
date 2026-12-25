package com.garulf.overwatch.stream

import com.garulf.overwatch.gamestream.GameStreamStatusException
import com.limelight.binding.video.FrameTiming
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

class StreamMessagesTest {
    @Test
    fun separatesSocketAndQueueDropsAndShowsPacketWaitInMilliseconds() {
        val waits = "%.2f / %.2f ms".format(1.25, 18.5)
        assertEquals(
            "TV packet drops: socket 2 · queue 3 · repaired 7\nPacket wait p95/p99: $waits",
            packetStatsText(2, 3, 7, 1250, 18500),
        )
    }

    @Test
    fun `shows how long frames wait for the TV`() {
        val timing = FrameTiming.of(LongArray(10) { -it * 16_000_000L - 2_500_000 }, 0, 16_000_000, 1_000_000_000)
        val text = "Wait for the TV: ${"%.1f".format(2.5)} ms, varies by ${"%.1f".format(0.0)} ms"
        assertEquals(text, frameTimingText(timing, followed = false))
        assertEquals("$text, PC follows the TV", frameTimingText(timing, followed = true))
    }

    @Test
    fun `says why the PC ended the stream`() {
        val noVideo = "No video arrived from your PC. A firewall may be blocking the stream."
        assertEquals(noVideo, terminationText(-100, wasConnected = true))
        assertEquals(noVideo, terminationText(-101, wasConnected = false))
        assertEquals("Your PC ended the stream unexpectedly.", terminationText(-102, wasConnected = true))
        assertEquals("Your PC stopped the stream because protected content is on screen.", terminationText(-103, wasConnected = true))
    }

    @Test
    fun `tells a lost connection from one that never came up`() {
        assertEquals("The connection to your PC was lost (error 110).", terminationText(110, wasConnected = true))
        assertEquals("Couldn't connect to your PC (error 110).", terminationText(110, wasConnected = false))
    }

    @Test
    fun `says why a game did not start`() {
        assertEquals("Your PC refused to start the game (status 503).", launchError(GameStreamStatusException(503)))
        assertEquals("Couldn't reach your PC. Check that it's on and on the same network.", launchError(IOException("timeout")))
        assertEquals("Something went wrong starting the stream.", launchError(IllegalStateException()))
    }

    @Test
    fun `names the step and the PC`() {
        assertEquals("Connecting: rtsp handshake", stageText("RTSP handshake"))
        assertEquals("Pair this TV with testhost in Settings > Integrations > Moonlight.", pairHowText("testhost"))
    }
}
