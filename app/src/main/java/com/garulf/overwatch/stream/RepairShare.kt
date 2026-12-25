package com.garulf.overwatch.stream

/** Packets the PC sent since the connection started, as unsigned 32 bit counters that wrap around. */
data class SentPackets(val video: Int, val repair: Int)

/** Works out how much repair data the PC adds to the video, from one call to the next. */
class RepairShare {
    private var last = SentPackets(0, 0)

    /** Returns null if no video was sent since the last call. */
    fun percentSince(sent: SentPackets): Int? {
        val video = (sent.video - last.video).toUInt().toLong()
        val repair = (sent.repair - last.repair).toUInt().toLong()
        last = sent
        return if (video == 0L) null else (repair * 100 / video).toInt()
    }
}
