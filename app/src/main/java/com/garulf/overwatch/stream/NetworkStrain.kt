package com.garulf.overwatch.stream

import kotlin.math.max

private const val WATCHED_SAMPLES = 5
private const val SLOW_SAMPLES = 4
private const val REPAIRED_SAMPLES = 3
private const val ROUND_TRIP_MARGIN_MS = 10.0
private const val VARIATION_MARGIN_MS = 5.0
private const val SAMPLES_TO_GET_USED_TO = 300

/** The control connection's smoothed round trip time and how much it varies. */
data class RoundTrip(val ms: Int, val variationMs: Int)

/**
 * Notices a network that is filling up before frames are lost: packets keep needing repair while round trips stay
 * slower and less even than usual. Either sign alone, or a single spike, is ordinary Wi-Fi noise.
 */
class NetworkStrain {
    private class Sample(val slow: Boolean, val repaired: Boolean)

    private val recent = ArrayDeque<Sample>()
    private val usualRoundTrip = UsualLevel(ROUND_TRIP_MARGIN_MS)
    private val usualVariation = UsualLevel(VARIATION_MARGIN_MS)

    val strained get() = recent.count { it.slow } >= SLOW_SAMPLES && recent.count { it.repaired } >= REPAIRED_SAMPLES

    /** Takes the packets repaired since the last sample. [roundTrip] is null while it isn't known. */
    fun sample(roundTrip: RoundTrip?, packetsRepaired: Long) {
        recent.addLast(Sample(slow = roundTrip != null && slowerThanUsual(roundTrip), repaired = packetsRepaired > 0))
        if (recent.size > WATCHED_SAMPLES) recent.removeFirst()
    }

    private fun slowerThanUsual(roundTrip: RoundTrip): Boolean {
        val slower = usualRoundTrip.isExceededBy(roundTrip.ms)
        val lessEven = usualVariation.isExceededBy(roundTrip.variationMs)
        return slower && lessEven
    }
}

/** Follows improvements at once and gets used to a lasting rise over minutes, so a changed route isn't held against it. */
private class UsualLevel(private val smallestMargin: Double) {
    private var usual: Double? = null

    fun isExceededBy(value: Int): Boolean {
        val before = usual ?: value.toDouble()
        usual = if (value < before) value.toDouble() else before + (value - before) / SAMPLES_TO_GET_USED_TO
        return value >= before + max(smallestMargin, before / 2)
    }
}
