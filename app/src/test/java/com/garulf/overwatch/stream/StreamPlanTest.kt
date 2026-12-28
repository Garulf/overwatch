package com.garulf.overwatch.stream

import com.garulf.overwatch.gamestream.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Test

private const val HOST_H264 = 0x1L
private const val HOST_HEVC = 0x100L
private const val HOST_HEVC_10 = 0x200L
private const val HOST_AV1 = 0x10000L
private const val HOST_AV1_10 = 0x20000L
private const val HOST_ALL = HOST_H264 or HOST_HEVC or HOST_HEVC_10 or HOST_AV1 or HOST_AV1_10

class StreamPlanTest {
    @Test
    fun compatibilityRetryLimitsOnlyThisSession() {
        val saved = StreamOptions(
            codec = StreamCodec.AV1, hdr = true, resolution = StreamResolution.UHD, frameRate = StreamFrameRate.MATCH_TV,
            quickRecovery = true, adaptiveRepair = true, pacing = StreamPacing.BALANCED, audio = StreamAudio.SURROUND_51,
        )
        val options = saved.compatibilityMode(HDR_TV)
        val plan = planStream(options, HDR_TV, FULL_DECODER, SERVER)
        assertFormats(FORMAT_H264, hdr = false, plan)
        assertEquals(1920, plan.width)
        assertEquals(60, plan.fps)
        assertEquals(StreamAudio.SURROUND_51, plan.audio)
        assertEquals(false, options.quickRecovery)
        assertEquals(false, options.followTv)
        assertEquals(false, options.adaptiveRepair)
        assertEquals(StreamPacing.LOWEST_LATENCY, options.pacing)
        assertEquals(StreamResolution.UHD, saved.resolution)
        val small = saved.copy(resolution = StreamResolution.HD, frameRate = StreamFrameRate.FPS_30)
        val limited = small.compatibilityMode(HDR_TV)
        assertEquals(StreamResolution.HD, limited.resolution)
        assertEquals(StreamFrameRate.FPS_30, limited.frameRate)
    }

    @Test
    fun hdrOffersThe10BitFormatsBothSidesSupport() {
        assertFormats(FORMAT_H264 or FORMAT_HEVC_MAIN10 or FORMAT_AV1_MAIN10, hdr = true, plan())
        assertFormats(FORMAT_H264 or FORMAT_HEVC_MAIN10, hdr = true, plan(codec = StreamCodec.HEVC))
        assertFormats(FORMAT_H264 or FORMAT_AV1_MAIN10, hdr = true, plan(codec = StreamCodec.AV1))
    }

    @Test
    fun hdrLeavesOutACodecWithout10Bit() {
        assertFormats(FORMAT_H264 or FORMAT_HEVC_MAIN10, hdr = true, plan(host = HOST_ALL xor HOST_AV1_10))
        assertFormats(FORMAT_H264 or FORMAT_AV1_MAIN10, hdr = true, plan(decoder = FULL_DECODER.copy(hevcMain10 = false)))
    }

    @Test
    fun thePickedCodecNeeds10BitForHdr() {
        assertFormats(FORMAT_H264, hdr = false, plan(codec = StreamCodec.H264))
        val hevcOnly = FULL_DECODER.copy(av1Main10 = false)
        assertFormats(FORMAT_H264 or FORMAT_AV1_MAIN8, hdr = false, plan(codec = StreamCodec.AV1, decoder = hevcOnly))
        val host = HOST_ALL xor HOST_HEVC_10
        assertFormats(FORMAT_H264 or FORMAT_HEVC, hdr = false, plan(codec = StreamCodec.HEVC, host = host))
    }

    @Test
    fun hdrNeedsTheSame10BitFormatOnBothSides() {
        val hevcDecoder = FULL_DECODER.copy(av1Main10 = false)
        val sdr = FORMAT_H264 or FORMAT_HEVC or FORMAT_AV1_MAIN8
        assertFormats(sdr, hdr = false, plan(decoder = hevcDecoder, host = HOST_ALL xor HOST_HEVC_10))
    }

    @Test
    fun sdrOffersThe8BitFormats() {
        val sdr = FORMAT_H264 or FORMAT_HEVC or FORMAT_AV1_MAIN8
        assertFormats(sdr, hdr = false, plan(wantsHdr = false))
        assertFormats(sdr, hdr = false, plan(tv = HDR_TV.copy(hdr10 = false)))
    }

    @Test
    fun tenBitSdrOffers10BitNextTo8Bit() {
        val sdr = FORMAT_H264 or FORMAT_HEVC or FORMAT_AV1_MAIN8
        val both = tenBitPlan()
        assertFormats(sdr or FORMAT_HEVC_MAIN10 or FORMAT_AV1_MAIN10, hdr = false, both)
        assertEquals(true, both.sdrTenBit)
        val hevcOnly = tenBitPlan(codec = StreamCodec.HEVC)
        assertFormats(FORMAT_H264 or FORMAT_HEVC or FORMAT_HEVC_MAIN10, hdr = false, hevcOnly)
    }

    @Test
    fun tenBitSdrNeedsNoHdrTvOrDecoder() {
        val decoder = FULL_DECODER.copy(hevcMain10 = false, av1Main10 = false)
        assertEquals(true, tenBitPlan(tv = HDR_TV.copy(hdr10 = false), decoder = decoder).sdrTenBit)
    }

    @Test
    fun tenBitSdrIsLeftOutWhenItCannotWork() {
        val eightBit = FULL_DECODER.copy(hevcTenBit = false, av1TenBit = false)
        listOf(tenBitPlan(decoder = eightBit), tenBitPlan(codec = StreamCodec.H264), plan(wantsHdr = false)).forEach {
            assertEquals(false, it.sdrTenBit)
            assertEquals(0, it.videoFormats and (FORMAT_HEVC_MAIN10 or FORMAT_AV1_MAIN10))
        }
    }

    @Test
    fun hdrWinsOver10BitSdr() {
        val options = StreamOptions(hdr = true, sdrTenBit = true)
        val plan = planStream(options, HDR_TV, FULL_DECODER, SERVER.copy(codecModeSupport = HOST_ALL))
        assertFormats(FORMAT_H264 or FORMAT_HEVC_MAIN10 or FORMAT_AV1_MAIN10, hdr = true, plan)
        assertEquals(false, plan.sdrTenBit)
    }

    @Test
    fun tenBitSdrNeverLaunchesInHdr() {
        assertEquals(null, launchParameters(StreamOptions(sdrTenBit = true))["hdrMode"])
    }

    @Test
    fun theSettingFollowsTheCodecInUse() {
        val hevc = setOf(StreamCodec.HEVC)
        assertEquals(true, StreamCodec.AUTO.streamsTenBit(hevc))
        assertEquals(true, StreamCodec.HEVC.streamsTenBit(hevc))
        assertEquals(false, StreamCodec.AV1.streamsTenBit(hevc))
        assertEquals(false, StreamCodec.H264.streamsTenBit(hevc))
        assertEquals(false, StreamCodec.AUTO.streamsTenBit(setOf(StreamCodec.AV1)))
    }

    @Test
    fun thePcIsToldTheRateTheTvSwitchedTo() {
        val planned = plan(tv = HDR_TV.copy(refreshRate = 59.94f))
        assertEquals(5_994, planned.refreshRateX100)
        assertEquals(planned.copy(refreshRateX100 = 11_988), planned.shownAt(119.88f))
    }

    @Test
    fun thePcAdaptsItsRepairDataOnlyWhenAsked() {
        assertEquals(null, launchParameters(StreamOptions())["rlFecPercentage"])
        assertEquals("auto", launchParameters(StreamOptions(adaptiveRepair = true))["rlFecPercentage"])
    }

    @Test
    fun trafficIsMarkedUnlessAskedOtherwise() {
        assertEquals(false, planStream(StreamOptions(), HDR_TV, FULL_DECODER, SERVER).unmarkedTraffic)
        assertEquals(true, planStream(StreamOptions(unmarkedTraffic = true), HDR_TV, FULL_DECODER, SERVER).unmarkedTraffic)
    }

    private fun launchParameters(options: StreamOptions) =
        launchQuery(planStream(options, HDR_TV, FULL_DECODER, SERVER), "1", ByteArray(16), 0, 1, "").toMap()

    private fun assertFormats(formats: Int, hdr: Boolean, plan: StreamPlan) {
        assertEquals(formats, plan.videoFormats)
        assertEquals(hdr, plan.hdr)
    }

    private fun tenBitPlan(
        codec: StreamCodec = StreamCodec.AUTO,
        tv: DisplayInfo = HDR_TV,
        decoder: DecoderSupport = FULL_DECODER,
    ) = planStream(StreamOptions(codec = codec, sdrTenBit = true), tv, decoder, SERVER.copy(codecModeSupport = HOST_ALL))

    private fun plan(
        codec: StreamCodec = StreamCodec.AUTO,
        wantsHdr: Boolean = true,
        tv: DisplayInfo = HDR_TV,
        decoder: DecoderSupport = FULL_DECODER,
        host: Long = HOST_ALL,
    ) = planStream(StreamOptions(codec = codec, hdr = wantsHdr), tv, decoder, SERVER.copy(codecModeSupport = host))

    private companion object {
        val HDR_TV = DisplayInfo(3840, 2160, 60f, hdr10 = true)
        val FULL_DECODER = DecoderSupport(hevc = true, hevcMain10 = true, av1 = true, av1Main10 = true, hevcTenBit = true, av1TenBit = true)
        val SERVER = ServerInfo("testhost", "id", "7.1.431.-1", 47984, mac = null, paired = true, currentGame = null)
    }
}
