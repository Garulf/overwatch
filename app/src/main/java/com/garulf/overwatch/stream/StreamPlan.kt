package com.garulf.overwatch.stream

import com.garulf.overwatch.gamestream.ServerInfo
import kotlin.math.roundToInt

const val FORMAT_H264 = 0x0001
const val FORMAT_HEVC = 0x0100
const val FORMAT_HEVC_MAIN10 = 0x0200
const val FORMAT_AV1_MAIN8 = 0x1000
const val FORMAT_AV1_MAIN10 = 0x2000

private const val HOST_HEVC_MAIN10 = 0x200L
private const val HOST_AV1_MAIN10 = 0x20000L
private const val MAX_WIDTH = 3840
private const val MAX_HEIGHT = 2160
private const val PACKET_SIZE = 1392
private const val STREAM_CFG_AUTO = 2
private const val ADAPTIVE_REPAIR_QUERY = "&rlFecPercentage=auto"
private const val HDR_QUERY =
    "&hdrMode=1&clientHdrCapVersion=0&clientHdrCapSupportedFlagsInUint32=0" +
        "&clientHdrCapMetaDataId=NV_STATIC_METADATA_TYPE_1&clientHdrCapDisplayData=0x0x0x0x0x0x0x0x0x0x0"

data class DisplayInfo(val width: Int, val height: Int, val refreshRate: Float, val hdr10: Boolean)

/** What a decoder can do besides H.264, which every stream can fall back to. Main 10 here means with HDR10. */
data class DecoderSupport(
    val hevc: Boolean,
    val hevcMain10: Boolean,
    val av1: Boolean,
    val av1Main10: Boolean,
    val hevcTenBit: Boolean = false,
    val av1TenBit: Boolean = false,
)

data class StreamPlan(
    val width: Int,
    val height: Int,
    val fps: Int,
    val bitrateKbps: Int,
    val autoBitrate: BitrateRange?,
    val videoFormats: Int,
    val audio: StreamAudio,
    val hdr: Boolean,
    val refreshRateX100: Int,
    val adaptiveRepair: Boolean,
    val unmarkedTraffic: Boolean,
    val sdrTenBit: Boolean,
) {
    /** 0 when the bitrate stays fixed. */
    val maxBitrateKbps get() = autoBitrate?.ceilingKbps ?: 0
    val packetSize get() = PACKET_SIZE
    val remoteMode get() = STREAM_CFG_AUTO
    val surroundAudioInfo get() = audioChannelMask(audio) shl 16 or audio.channels
    val audioConfiguration get() = (audioChannelMask(audio) shl 16) or (audio.channels shl 8) or 0xCA

    /** Starts an Automatic bitrate at [kbps], the one in use before the stream dropped. */
    fun continuingAt(kbps: Int?): StreamPlan {
        val range = autoBitrate
        if (kbps == null || range == null) return this
        return copy(bitrateKbps = kbps, autoBitrate = range.copy(startKbps = kbps))
    }

    /** Tells the PC the rate the TV really shows the stream at, which may differ from the one it had while planning. */
    fun shownAt(refreshRate: Float): StreamPlan = copy(refreshRateX100 = timesHundred(refreshRate))
}

private fun timesHundred(refreshRate: Float): Int = (refreshRate * 100).roundToInt()

fun audioChannelMask(audio: StreamAudio): Int = when (audio) {
    StreamAudio.STEREO -> 0x3
    StreamAudio.SURROUND_51 -> 0x3F
    StreamAudio.SURROUND_71 -> 0x63F
}

/** True when the TV, its decoder and the host can all stream HDR10 with a codec the options allow. */
fun canStreamHdr(options: StreamOptions, display: DisplayInfo, decoder: DecoderSupport, server: ServerInfo): Boolean =
    options.hdr && display.hdr10 && hdrFormats(options.codec, decoder, server) != 0

fun planStream(options: StreamOptions, display: DisplayInfo, decoder: DecoderSupport, server: ServerInfo): StreamPlan {
    val (width, height) = when (options.resolution) {
        StreamResolution.MATCH_TV -> minOf(display.width, MAX_WIDTH) to minOf(display.height, MAX_HEIGHT)
        else -> options.resolution.width to options.resolution.height
    }
    val fps = when (options.frameRate) {
        StreamFrameRate.MATCH_TV -> display.refreshRate.roundToInt().coerceIn(30, 120)
        else -> options.frameRate.fps
    }
    val hdr = canStreamHdr(options, display, decoder, server)
    val sdrTenBitFormats = if (options.sdrTenBit && !hdr) sdrTenBitFormats(options.codec, decoder) else 0
    val autoBitrate = if (options.bitrateKbps == null) autoBitrateRange(width, height, fps) else null
    return StreamPlan(
        width = width,
        height = height,
        fps = fps,
        bitrateKbps = options.bitrateKbps ?: autoBitrateKbps(width, height, fps),
        autoBitrate = autoBitrate,
        videoFormats = videoFormats(options.codec, decoder, server, hdr) or sdrTenBitFormats,
        audio = options.audio,
        hdr = hdr,
        refreshRateX100 = timesHundred(display.refreshRate),
        adaptiveRepair = options.adaptiveRepair,
        unmarkedTraffic = options.unmarkedTraffic,
        sdrTenBit = sdrTenBitFormats != 0,
    )
}

/** With HDR only the 10-bit formats join H.264, or an 8-bit one of another codec could be picked over them. */
fun videoFormats(codec: StreamCodec, decoder: DecoderSupport, server: ServerInfo, hdr: Boolean): Int {
    if (hdr) return FORMAT_H264 or hdrFormats(codec, decoder, server)
    var formats = FORMAT_H264
    if (decoder.hevc && codec.allows(StreamCodec.HEVC)) formats = formats or FORMAT_HEVC
    if (decoder.av1 && codec.allows(StreamCodec.AV1)) formats = formats or FORMAT_AV1_MAIN8
    return formats
}

/** These join the 8-bit formats, because only the connection finds out whether the PC streams SDR in 10 bits. */
private fun sdrTenBitFormats(codec: StreamCodec, decoder: DecoderSupport): Int {
    val hevc = if (decoder.hevcTenBit && codec.allows(StreamCodec.HEVC)) FORMAT_HEVC_MAIN10 else 0
    val av1 = if (decoder.av1TenBit && codec.allows(StreamCodec.AV1)) FORMAT_AV1_MAIN10 else 0
    return hevc or av1
}

private fun hdrFormats(codec: StreamCodec, decoder: DecoderSupport, server: ServerInfo): Int {
    var formats = 0
    if (decoder.hevcMain10 && codec.allows(StreamCodec.HEVC) && server.offers(HOST_HEVC_MAIN10)) {
        formats = formats or FORMAT_HEVC_MAIN10
    }
    if (decoder.av1Main10 && codec.allows(StreamCodec.AV1) && server.offers(HOST_AV1_MAIN10)) {
        formats = formats or FORMAT_AV1_MAIN10
    }
    return formats
}

private fun StreamCodec.allows(codec: StreamCodec) = this == StreamCodec.AUTO || this == codec

private fun ServerInfo.offers(codecMode: Long) = (codecModeSupport and codecMode) != 0L

/** Query parameters for `/launch` and `/resume`, as Moonlight sends them. */
fun launchQuery(
    plan: StreamPlan,
    appId: String,
    riKey: ByteArray,
    riKeyId: Int,
    gamepadMask: Int,
    coreParameters: String,
): List<Pair<String, String>> {
    val raw = buildString {
        append("appid=").append(appId)
        append("&mode=").append(plan.width).append('x').append(plan.height).append('x').append(plan.fps)
        append("&additionalStates=1&sops=1")
        append("&rikey=").append(riKey.toHex())
        append("&rikeyid=").append(riKeyId)
        if (plan.hdr) append(HDR_QUERY)
        if (plan.adaptiveRepair) append(ADAPTIVE_REPAIR_QUERY)
        append("&localAudioPlayMode=0")
        append("&surroundAudioInfo=").append(plan.surroundAudioInfo)
        append("&remoteControllersBitmap=").append(gamepadMask)
        append("&gcmap=").append(gamepadMask)
        append("&gcpersist=0")
        append(coreParameters)
    }
    return raw.split('&').filter { it.isNotEmpty() }.map { it.substringBefore('=') to it.substringAfter('=', "") }
}

private fun ByteArray.toHex(): String = joinToString("") { "%02X".format(it) }
