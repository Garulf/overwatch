package com.garulf.overwatch.stream

import kotlin.math.max

private const val MIN_FLOOR_KBPS = 3_000
private const val FLOOR_DIVISOR = 4
private const val LOSS_WINDOW_MS = 2_000L
private const val LOSS_PERCENT = 3
private const val REPAIR_PERCENT = 2
private const val DROP_PERCENT = 70
private const val CLIMB_PERCENT = 110
private const val SETTLE_MS = 3_000L
private const val CLEAN_MS = 15_000L
private const val CLIMB_TRIAL_MS = 10_000L
private const val FIRST_BLOCK_MS = 60_000L
private const val LONGEST_BLOCK_MS = 300_000L
private const val MIN_FRAME_SHARE = 3
private const val UNSIGNED_INT = 0xFFFFFFFFL

data class BitrateRange(val floorKbps: Int, val startKbps: Int, val ceilingKbps: Int)

fun bitrateRange(startKbps: Int, ceilingKbps: Int) =
    BitrateRange(minOf(startKbps, max(startKbps / FLOOR_DIVISOR, MIN_FLOOR_KBPS)), startKbps, ceilingKbps)

/** Totals since the connection started, as unsigned 32 bit counters that wrap around. */
data class ReceiveStats(
    val frames: Long,
    val framesLost: Long,
    val packets: Long,
    val packetsRepaired: Long,
    val bytes: Long,
) {
    operator fun minus(earlier: ReceiveStats) = ReceiveStats(
        (frames - earlier.frames) and UNSIGNED_INT,
        (framesLost - earlier.framesLost) and UNSIGNED_INT,
        (packets - earlier.packets) and UNSIGNED_INT,
        (packetsRepaired - earlier.packetsRepaired) and UNSIGNED_INT,
        (bytes - earlier.bytes) and UNSIGNED_INT,
    )
}

/** Decides the bitrate of a running stream: down at once when frames are lost, up slowly while none are. */
class AutoBitrate(val range: BitrateRange, private val fps: Int) {
    private class Sample(val atMs: Long, val stats: ReceiveStats)

    private data class Rate(
        val kbps: Int,
        val climbedAtMs: Long? = null,
        val blockedKbps: Int = Int.MAX_VALUE,
        val blockedUntilMs: Long = 0,
        val blockMs: Long = FIRST_BLOCK_MS,
    )

    private var rate = Rate(range.startKbps)
    private var rateBeforeSample = rate
    val currentKbps get() = rate.kbps

    private val recent = ArrayDeque<Sample>()
    private var settledAtMs = 0L
    private var cleanSince: Sample? = null

    /** Takes the totals about once a second. Returns the new bitrate when it should change. */
    fun sample(stats: ReceiveStats, nowMs: Long): Int? {
        rateBeforeSample = rate
        val sample = Sample(nowMs, stats)
        val previous = recent.lastOrNull()
        if (previous == null) settledAtMs = nowMs + SETTLE_MS
        if (previous == null || nowMs < settledAtMs) {
            startOver(sample)
            return null
        }
        recent.addLast(sample)
        while (recent.size > 2 && nowMs - recent[1].atMs >= LOSS_WINDOW_MS) recent.removeFirst()
        if ((stats - previous.stats).framesLost > 0) cleanSince = null
        val change = if (losingFrames()) lowered(nowMs) else climbed(sample)
        if (change != null) startOver(sample)
        return change
    }

    /** Takes back the change [sample] just returned, because the PC never got it. */
    fun notSent() {
        rate = rateBeforeSample
    }

    private fun startOver(sample: Sample) {
        recent.clear()
        recent.addLast(sample)
        cleanSince = sample
    }

    private fun losingFrames(): Boolean {
        if (recent.last().atMs - recent.first().atMs < LOSS_WINDOW_MS) return false
        val window = recent.last().stats - recent.first().stats
        return window.framesLost > 1 && window.framesLost * 100 >= window.frames * LOSS_PERCENT
    }

    private fun lowered(nowMs: Long): Int? {
        val climbed = rate.climbedAtMs
        if (climbed != null && nowMs - climbed <= CLIMB_TRIAL_MS) block(nowMs)
        rate = rate.copy(climbedAtMs = null)
        settledAtMs = nowMs + SETTLE_MS
        return changeTo(currentKbps * DROP_PERCENT / 100)
    }

    private fun block(nowMs: Long) {
        rate = rate.copy(
            blockedKbps = currentKbps,
            blockedUntilMs = nowMs + rate.blockMs,
            blockMs = (rate.blockMs * 2).coerceAtMost(LONGEST_BLOCK_MS),
        )
    }

    private fun climbed(sample: Sample): Int? {
        val since = cleanSince ?: sample.also { cleanSince = it }
        val cleanMs = sample.atMs - since.atMs
        if (cleanMs < CLEAN_MS) return null
        cleanSince = sample
        val period = sample.stats - since.stats
        val tooManyRepairs = period.packetsRepaired * 100 >= period.packets * REPAIR_PERCENT
        if (tooManyRepairs || provesLittle(period, cleanMs)) return null
        val next = currentKbps * CLIMB_PERCENT / 100
        if (next >= rate.blockedKbps && sample.atMs < rate.blockedUntilMs) return null
        return changeTo(next)?.also { rate = rate.copy(climbedAtMs = sample.atMs) }
    }

    /**
     * True when the stream used too little of its bitrate to show what the network can take. Each frame may only use
     * its own share, so a game that runs at half the stream's frame rate is expected to send half as much.
     */
    private fun provesLittle(period: ReceiveStats, periodMs: Long): Boolean {
        val fullFrames = fps * periodMs / 1000
        if (period.frames * MIN_FRAME_SHARE < fullFrames) return true
        val expectedKbps = currentKbps * minOf(period.frames, fullFrames) / fullFrames
        return period.bytes * 8 / periodMs < expectedKbps / 2
    }

    private fun changeTo(kbps: Int): Int? {
        val allowed = kbps.coerceIn(range.floorKbps, range.ceilingKbps)
        if (allowed == currentKbps) return null
        rate = rate.copy(kbps = allowed)
        return allowed
    }
}
