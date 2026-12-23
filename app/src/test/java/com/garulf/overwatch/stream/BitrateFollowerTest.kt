package com.garulf.overwatch.stream

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

private const val FIRST_DROP_SAMPLE = 5
private const val SECOND_DROP_SAMPLE = 9

class BitrateFollowerTest {
    private val bitrate = AutoBitrate(BitrateRange(5_000, 20_000, 40_000), fps = 60)
    private val ticket = ConnectionTicket()
    private val gate = ConnectionGate(interruptNative = {}, stopNative = {}).apply { start(ticket) { 0 } }
    private val sent = mutableListOf<Int>()
    private var samples = 0

    @Test
    fun `sends a change and ends with the connection`() = runTest {
        follower(endsAfter = FIRST_DROP_SAMPLE).run()
        assertEquals(listOf(14_000), sent)
        assertEquals(14_000, bitrate.currentKbps)
    }

    @Test
    fun `a change that failed to send is tried again`() = runTest {
        follower(endsAfter = SECOND_DROP_SAMPLE, sendWorks = { sent.size > 1 }).run()
        assertEquals(listOf(14_000, 14_000), sent)
        assertEquals(14_000, bitrate.currentKbps)
    }

    @Test
    fun `a change decided while the connection is dropped is neither sent nor kept`() = runTest {
        follower(endsAfter = SECOND_DROP_SAMPLE, afterMeasuring = { if (samples == FIRST_DROP_SAMPLE) ticket.drop() }).run()
        assertEquals(FIRST_DROP_SAMPLE, samples)
        assertEquals(emptyList<Int>(), sent)
        assertEquals(20_000, bitrate.currentKbps)
    }

    /** Follows a stream that loses 10 of its 60 frames every second. */
    private fun follower(endsAfter: Int, sendWorks: () -> Boolean = { true }, afterMeasuring: () -> Unit = {}) = BitrateFollower(
        bitrate,
        measure = {
            if (samples == endsAfter) ticket.drop()
            gate.whileConnected(ticket) { nextSample() }?.also { afterMeasuring() }
        },
        send = { kbps ->
            gate.whileConnected(ticket) {
                sent += kbps
                sendWorks()
            } ?: false
        },
        nowMs = { samples * 1_000L },
    )

    private fun nextSample(): NetworkSample {
        samples++
        val seconds = samples.toLong()
        return NetworkSample(
            ReceiveStats(
                frames = seconds * 60, framesLost = seconds * 10, packets = seconds * 2_400, packetsRepaired = 0,
                bytes = seconds * 2_000_000,
            ),
            roundTrip = null,
        )
    }
}
