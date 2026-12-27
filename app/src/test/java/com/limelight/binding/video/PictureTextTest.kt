package com.limelight.binding.video

import android.media.MediaFormat
import com.limelight.nvstream.jni.MoonBridge
import org.junit.Assert.assertEquals
import org.junit.Test

private const val NOT_REPORTED = 0

class PictureTextTest {
    @Test
    fun `the picture is told apart from everything received`() {
        val window = VideoStats().apply {
            pictureBytes = 2_875_000
            receivedBytes = 5_000_000
        }
        val both = VideoStats().apply {
            add(window)
            add(VideoStats().apply { copy(window) })
        }
        assertEquals("Picture: 23.0 Mbps of 40.0 Mbps received", PictureText.rates(both, 2f))
        both.clear()
        assertEquals("Picture: 0.0 Mbps of 0.0 Mbps received", PictureText.rates(both, 1f))
    }

    @Test
    fun `no time passed is no bitrate`() {
        val window = VideoStats().apply { pictureBytes = 1 }
        assertEquals("Picture: 0.0 Mbps of 0.0 Mbps received", PictureText.rates(window, 0f))
    }

    @Test
    fun `the received total carries on when its counter wraps around`() {
        val counter = ReceivedBytes()
        assertEquals(4_294_967_000, counter.since(4_294_967_000))
        assertEquals(1_296, counter.since(1_000))
        assertEquals(0, counter.since(1_000))
    }

    @Test
    fun `names the codec and bit depth`() {
        assertEquals("H.264 8 bit SDR", format(MoonBridge.VIDEO_FORMAT_H264, MediaFormat.COLOR_TRANSFER_SDR_VIDEO))
        assertEquals("HEVC 8 bit SDR", format(MoonBridge.VIDEO_FORMAT_H265, MediaFormat.COLOR_TRANSFER_SDR_VIDEO))
        assertEquals("AV1 8 bit SDR", format(MoonBridge.VIDEO_FORMAT_AV1_MAIN8, MediaFormat.COLOR_TRANSFER_SDR_VIDEO))
        assertEquals("AV1 10 bit HDR", format(MoonBridge.VIDEO_FORMAT_AV1_MAIN10, MediaFormat.COLOR_TRANSFER_ST2084))
    }

    @Test
    fun `ten bits alone are not HDR`() {
        val main10 = MoonBridge.VIDEO_FORMAT_H265_MAIN10
        assertEquals("HEVC 10 bit SDR", format(main10, MediaFormat.COLOR_TRANSFER_SDR_VIDEO, pcSaysHdr = true))
        assertEquals("HEVC 10 bit HDR", format(main10, MediaFormat.COLOR_TRANSFER_ST2084))
        assertEquals("HEVC 10 bit HDR", format(main10, MediaFormat.COLOR_TRANSFER_HLG))
    }

    @Test
    fun `the PC's word counts when the decoder reports no colour`() {
        val main10 = MoonBridge.VIDEO_FORMAT_H265_MAIN10
        assertEquals("HEVC 10 bit HDR", format(main10, NOT_REPORTED, pcSaysHdr = true))
        assertEquals("HEVC 10 bit SDR", format(main10, NOT_REPORTED, pcSaysHdr = false))
    }

    private fun format(videoFormat: Int, transfer: Int, pcSaysHdr: Boolean = false) =
        PictureText.format(videoFormat, transfer, pcSaysHdr)
}
