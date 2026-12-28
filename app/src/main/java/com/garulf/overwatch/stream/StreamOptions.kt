package com.garulf.overwatch.stream

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class StreamClient(val label: String) {
    OVERWATCH("Overwatch"),
    MOONLIGHT_APP("Moonlight app"),
}

enum class StreamResolution(val label: String, val width: Int, val height: Int) {
    MATCH_TV("Match TV", 0, 0),
    UHD("4K", 3840, 2160),
    QHD("1440p", 2560, 1440),
    FHD("1080p", 1920, 1080),
    HD("720p", 1280, 720),
}

enum class StreamFrameRate(val label: String, val fps: Int) {
    FPS_30("30 fps", 30),
    FPS_60("60 fps", 60),
    MATCH_TV("Match TV", 0),
}

enum class StreamCodec(val label: String) {
    AUTO("Automatic"),
    H264("H.264"),
    HEVC("HEVC"),
    AV1("AV1"),
}

/** True when a stream with this codec setting can use one of the [tenBit] codecs. Automatic never picks AV1. */
fun StreamCodec.streamsTenBit(tenBit: Set<StreamCodec>): Boolean =
    (if (this == StreamCodec.AUTO) StreamCodec.HEVC else this) in tenBit

enum class StreamAudio(val label: String, val channels: Int) {
    STEREO("Stereo", 2),
    SURROUND_51("5.1 surround", 6),
    SURROUND_71("7.1 surround", 8),
}

enum class StreamPacing(val label: String) {
    LOWEST_LATENCY("Lowest latency"),
    BALANCED("Balanced"),
    SMOOTHEST("Smoothest"),
}

@Serializable
data class StreamOptions(
    val resolution: StreamResolution = StreamResolution.MATCH_TV,
    val frameRate: StreamFrameRate = StreamFrameRate.FPS_60,
    val bitrateKbps: Int? = null,
    val codec: StreamCodec = StreamCodec.AUTO,
    val hdr: Boolean = false,
    val audio: StreamAudio = StreamAudio.STEREO,
    val pacing: StreamPacing = StreamPacing.LOWEST_LATENCY,
    val showStats: Boolean = false,
    val rumble: Boolean = true,
    val quickRecovery: Boolean = false,
    val followTv: Boolean = true,
    val adaptiveRepair: Boolean = false,
    val unmarkedTraffic: Boolean = false,
    val sdrTenBit: Boolean = false,
)

internal fun StreamOptions.compatibilityMode(tv: DisplayInfo): StreamOptions {
    val small = resolution == StreamResolution.HD || tv.height < 1080
    val slow = frameRate == StreamFrameRate.FPS_30 || tv.refreshRate < 50f
    return copy(
        resolution = if (small) StreamResolution.HD else StreamResolution.FHD,
        frameRate = if (slow) StreamFrameRate.FPS_30 else StreamFrameRate.FPS_60,
        codec = StreamCodec.H264,
        hdr = false,
        quickRecovery = false,
        followTv = false,
        adaptiveRepair = false,
        pacing = StreamPacing.LOWEST_LATENCY,
    )
}

val BITRATE_CHOICES_KBPS = listOf(5_000, 10_000, 20_000, 30_000, 40_000, 60_000, 80_000, 100_000, 150_000)

private val PIXEL_STEPS = intArrayOf(640 * 360, 854 * 480, 1280 * 720, 1920 * 1080, 2560 * 1440, 3840 * 2160)
private val FACTOR_STEPS = intArrayOf(1, 2, 5, 10, 20, 40)
private const val BASE_FPS = 30f
private const val LINEAR_FPS_LIMIT = 60
private const val AUTO_BITRATE_CAP_KBPS = 25_000
private const val AUTO_BITRATE_CEILING_KBPS = 40_000

/** Half of Moonlight's default, capped, because the TV sticks' Wi-Fi drops packets at Moonlight's own numbers. */
fun autoBitrateKbps(width: Int, height: Int, fps: Int): Int =
    (moonlightBitrateKbps(width, height, fps) / 2).coerceAtMost(AUTO_BITRATE_CAP_KBPS)

/** How far the Automatic bitrate may move while streaming, on hosts that can change it. */
fun autoBitrateRange(width: Int, height: Int, fps: Int): BitrateRange = bitrateRange(
    startKbps = autoBitrateKbps(width, height, fps),
    ceilingKbps = moonlightBitrateKbps(width, height, fps).coerceAtMost(AUTO_BITRATE_CEILING_KBPS),
)

/** Moonlight's default bitrate table: interpolated by pixel count, scaled by frame rate. */
private fun moonlightBitrateKbps(width: Int, height: Int, fps: Int): Int {
    val fpsFactor = (if (fps <= LINEAR_FPS_LIMIT) fps.toFloat() else sqrt(fps / 60f) * 60f) / BASE_FPS
    return (resolutionFactor(width * height) * fpsFactor).roundToInt() * 1000
}

private fun resolutionFactor(pixels: Int): Float {
    if (pixels <= PIXEL_STEPS.first()) return FACTOR_STEPS.first().toFloat()
    val upper = PIXEL_STEPS.indexOfFirst { pixels <= it }
    if (upper < 0) return FACTOR_STEPS.last().toFloat()
    val lower = upper - 1
    val span = (pixels - PIXEL_STEPS[lower]).toFloat() / (PIXEL_STEPS[upper] - PIXEL_STEPS[lower])
    return FACTOR_STEPS[lower] + span * (FACTOR_STEPS[upper] - FACTOR_STEPS[lower])
}

fun bitrateLabel(kbps: Int?): String = if (kbps == null) "Automatic" else "${kbps / 1000} Mbps"
