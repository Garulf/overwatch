package com.garulf.overwatch.stream

import kotlinx.coroutines.delay

private const val CHECK_MS = 1000L

class NetworkSample(val stats: ReceiveStats, val roundTrip: RoundTrip?)

/**
 * Keeps one connection at the bitrate [bitrate] decides on. Sending may block, so run it off the main thread. The next
 * sample waits for the send before it, so there is never more than one change on its way to the PC.
 */
class BitrateFollower(
    private val bitrate: AutoBitrate,
    private val measure: () -> NetworkSample?,
    private val send: (Int) -> Boolean,
    private val nowMs: () -> Long,
) {
    /** Returns once [measure] returns null because the connection is gone. */
    suspend fun run() {
        while (true) {
            val network = measure() ?: return
            val changed = bitrate.sample(network.stats, nowMs(), network.roundTrip)
            if (changed != null && !send(changed)) bitrate.notSent()
            delay(CHECK_MS)
        }
    }
}
