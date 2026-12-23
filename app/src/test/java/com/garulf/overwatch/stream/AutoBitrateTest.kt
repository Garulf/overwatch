package com.garulf.overwatch.stream

import com.garulf.overwatch.gamestream.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class AutoBitrateTest {
    @Test
    fun asksForHalfOfMoonlightsTable() {
        assertEquals(5_000, autoBitrateKbps(1280, 720, 60))
        assertEquals(10_000, autoBitrateKbps(1920, 1080, 60))
        assertEquals(20_000, autoBitrateKbps(2560, 1440, 60))
        assertEquals(10_000, autoBitrateKbps(2560, 1440, 30))
        assertEquals(20_000, autoBitrateKbps(3840, 2160, 30))
    }

    @Test
    fun neverAsksForMoreThanTheCap() {
        assertEquals(25_000, autoBitrateKbps(3840, 2160, 60))
        assertEquals(25_000, autoBitrateKbps(3840, 2160, 120))
        assertEquals(25_000, autoBitrateKbps(2560, 1440, 120))
    }

    @Test
    fun aPickedBitrateIsUsedAsPicked() {
        BITRATE_CHOICES_KBPS.forEach { picked -> assertEquals(picked, plannedBitrate(picked)) }
    }

    @Test
    fun automaticUsesTheLoweredTable() {
        assertEquals(25_000, plannedBitrate(null))
    }

    @Test
    fun theOverlayShowsTheCurrentBitrateAndItsLimit() {
        assertEquals("Bitrate: 14 Mbps, automatic up to 40", autoBitrateText(14_000, 40_000))
    }

    @Test
    fun onlyAutomaticMayChangeWhileStreaming() {
        assertEquals(40_000, plan(null).maxBitrateKbps)
        assertEquals(0, plan(20_000).maxBitrateKbps)
    }

    @Test
    fun aReconnectKeepsTheBitrateTheNetworkCouldTake() {
        val continued = plan(null).continuingAt(12_000)
        assertEquals(12_000, continued.bitrateKbps)
        assertEquals(BitrateRange(floorKbps = 6_250, startKbps = 12_000, ceilingKbps = 40_000), continued.autoBitrate)
    }

    @Test
    fun aReconnectLeavesAPickedBitrateAlone() {
        assertEquals(plan(20_000), plan(20_000).continuingAt(12_000))
        assertEquals(plan(null), plan(null).continuingAt(null))
    }

    private fun plannedBitrate(picked: Int?) = plan(picked).bitrateKbps

    private fun plan(picked: Int?) = planStream(StreamOptions(bitrateKbps = picked), TV, H264_DECODER, SERVER)
}

private val TV = DisplayInfo(3840, 2160, 60f, hdr10 = false)
private val H264_DECODER = DecoderSupport(avc = true, hevc = false, hevcMain10 = false, av1 = false, av1Main10 = false)
private val SERVER = ServerInfo("testhost", "id", "7.1.431.-1", 47984, mac = null, paired = true, currentGame = null)
