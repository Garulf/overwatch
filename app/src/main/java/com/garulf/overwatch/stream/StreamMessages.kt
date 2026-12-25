package com.garulf.overwatch.stream

import com.garulf.overwatch.gamestream.GameStreamStatusException
import com.limelight.binding.video.FrameTiming
import java.io.IOException

private const val NANOS_PER_MS = 1_000_000.0
internal const val GRACEFUL = 0
private const val NO_VIDEO_TRAFFIC = -100
private const val NO_VIDEO_FRAME = -101
private const val ENDED_EARLY = -102
private const val PROTECTED_CONTENT = -103
private const val FRAME_CONVERSION = -104

internal const val NO_PC = "Set up your gaming PC in Settings > Integrations > Moonlight."
internal const val STILL_STOPPING = "The last stream is still closing. Try again in a moment."

internal fun pairHowText(pcName: String) = "Pair this TV with $pcName in Settings > Integrations > Moonlight."

internal fun launchError(e: Exception): String = when (e) {
    is GameStreamStatusException -> "Your PC refused to start the game (status ${e.code})."
    is IOException -> "Couldn't reach your PC. Check that it's on and on the same network."
    else -> "Something went wrong starting the stream."
}

/** False when the PC ended the stream on purpose or would only fail the same way again. */
internal fun worthReconnecting(errorCode: Int, wasStreaming: Boolean, pickingUp: Boolean): Boolean = when (errorCode) {
    NO_VIDEO_TRAFFIC, NO_VIDEO_FRAME -> pickingUp
    ENDED_EARLY, PROTECTED_CONTENT, FRAME_CONVERSION -> false
    else -> wasStreaming || pickingUp
}

internal fun packetStatsText(socket: Long, queue: Long, repaired: Long, p95Us: Long, p99Us: Long): String =
    "TV packet drops: socket $socket · queue $queue · repaired $repaired\n" +
        "Packet wait p95/p99: %.2f / %.2f ms".format(p95Us / 1000.0, p99Us / 1000.0)

internal fun autoBitrateText(currentKbps: Int, ceilingKbps: Int): String =
    "Bitrate: ${bitrateLabel(currentKbps)}, automatic up to ${ceilingKbps / 1000}"

internal fun frameTimingText(timing: FrameTiming, followed: Boolean): String {
    val wait = "%.1f".format(timing.averageWaitNanos / NANOS_PER_MS)
    val spread = "%.1f".format(timing.spreadNanos / NANOS_PER_MS)
    return "Wait for the TV: $wait ms, varies by $spread ms" + if (followed) ", PC follows the TV" else ""
}

internal fun repairShareText(percent: Int): String = "Sent for repairs: $percent% on top of the video"

internal fun lossRecoveryText(quick: Boolean): String = if (quick) "Loss recovery: quick" else "Loss recovery: full picture"

internal fun stageText(stage: String): String = "Connecting: ${stage.lowercase()}"

internal fun terminationText(errorCode: Int, wasConnected: Boolean): String = when (errorCode) {
    NO_VIDEO_TRAFFIC, NO_VIDEO_FRAME -> "No video arrived from your PC. A firewall may be blocking the stream."
    ENDED_EARLY -> "Your PC ended the stream unexpectedly."
    PROTECTED_CONTENT -> "Your PC stopped the stream because protected content is on screen."
    else -> if (wasConnected) "The connection to your PC was lost (error $errorCode)." else "Couldn't connect to your PC (error $errorCode)."
}
