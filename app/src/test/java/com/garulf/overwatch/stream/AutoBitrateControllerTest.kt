package com.garulf.overwatch.stream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val COUNTER_SIZE = 1L shl 32
private val CALM = RoundTrip(ms = 4, variationMs = 1)
private val SLOW = RoundTrip(ms = 30, variationMs = 10)

class AutoBitrateControllerTest {
    @Test
    fun rangesFollowTheStreamMode() {
        assertEquals(BitrateRange(3_000, 10_000, 20_000), autoBitrateRange(1920, 1080, 60))
        assertEquals(BitrateRange(5_000, 20_000, 40_000), autoBitrateRange(2560, 1440, 60))
        assertEquals(BitrateRange(6_250, 25_000, 40_000), autoBitrateRange(3840, 2160, 60))
    }

    @Test
    fun theFloorIsNeverAboveTheStart() {
        assertEquals(BitrateRange(2_000, 2_000, 4_000), bitrateRange(2_000, 4_000))
    }

    @Test
    fun oneLostFrameChangesNothing() {
        val stream = FakeStream().settled()
        assertNull(stream.second(lost = 1))
        assertNull(stream.seconds(5))
    }

    @Test
    fun aLossBurstLowersTheBitrateOnceThenWaits() {
        val stream = FakeStream().settled()
        stream.second()
        assertEquals(14_000, stream.second(lost = 10))
        assertNull(stream.second(lost = 10))
        assertNull(stream.second(lost = 10))
        assertNull(stream.seconds(5))
        assertEquals(14_000, stream.bitrate.currentKbps)
    }

    @Test
    fun lastingLossStopsAtTheFloor() {
        val stream = FakeStream().settled()
        repeat(60) { stream.second(lost = 10) }
        assertEquals(5_000, stream.bitrate.currentKbps)
    }

    @Test
    fun lossRightAfterConnectingIsIgnored() {
        val stream = FakeStream()
        stream.second(lost = 30)
        stream.second(lost = 30)
        assertNull(stream.seconds(5))
    }

    @Test
    fun fifteenCleanSecondsRaiseTheBitrateByATenth() {
        val stream = FakeStream().settled()
        assertNull(stream.seconds(14))
        assertEquals(22_000, stream.second())
    }

    @Test
    fun aLostFrameRestartsTheCleanPeriod() {
        val stream = FakeStream().settled()
        stream.seconds(14)
        assertNull(stream.second(lost = 1))
        assertNull(stream.seconds(14))
        assertEquals(22_000, stream.second())
    }

    @Test
    fun cleanStreamingStopsAtTheCeiling() {
        val stream = FakeStream().settled()
        stream.seconds(600)
        assertEquals(40_000, stream.bitrate.currentKbps)
    }

    @Test
    fun repairedPacketsHoldTheBitrate() {
        val stream = FakeStream().settled()
        repeat(60) { assertNull(stream.second(repaired = 60)) }
    }

    @Test
    fun aStillPictureHoldsTheBitrate() {
        val stream = FakeStream().settled()
        repeat(60) { assertNull(stream.second(usage = 0.2)) }
    }

    @Test
    fun aGameAtHalfTheFrameRateStillClimbs() {
        val stream = FakeStream().settled()
        repeat(15) { stream.second(frames = 30, usage = 0.4) }
        assertEquals(22_000, stream.bitrate.currentKbps)
    }

    @Test
    fun aFewLargeFramesHoldTheBitrate() {
        val stream = FakeStream().settled()
        repeat(60) { assertNull(stream.second(frames = 5, usage = 0.07)) }
    }

    @Test
    fun aClimbThatKeepsFailingIsRetriedLessAndLess() {
        val stream = FakeStream(limitKbps = 21_800).settled()
        val climbs = mutableListOf<Long>()
        repeat(600) {
            val before = stream.bitrate.currentKbps
            val after = stream.second() ?: before
            if (after > 21_800 && before <= 21_800) climbs += stream.nowMs
        }
        val waits = climbs.zipWithNext { a, b -> b - a }
        assertTrue("climbs at $climbs", waits.size >= 3)
        assertTrue("waits $waits", waits[0] >= 60_000 && waits[1] >= 120_000 && waits[2] >= 240_000)
    }

    @Test
    fun countersMayWrapAround() {
        val stream = FakeStream(firstCount = COUNTER_SIZE - 200).settled()
        assertNull(stream.seconds(14))
        assertEquals(22_000, stream.second())
    }

    @Test
    fun aDropThatWasNotSentIsTriedAgain() {
        val stream = FakeStream().settled()
        stream.second()
        assertEquals(14_000, stream.second(lost = 10))
        stream.bitrate.notSent()
        assertEquals(20_000, stream.bitrate.currentKbps)
        repeat(3) { assertNull(stream.second(lost = 10)) }
        assertEquals(14_000, stream.second(lost = 10))
    }

    @Test
    fun aDropThatWasNotSentBlocksNoClimb() {
        val stream = FakeStream().settled()
        assertEquals(22_000, stream.seconds(15))
        stream.second()
        assertEquals(15_400, stream.second(lost = 10))
        stream.bitrate.notSent()
        assertEquals(24_200, stream.seconds(17))
    }

    @Test
    fun aClimbThatWasNotSentIsNotBlamedForLoss() {
        val stream = FakeStream(range = BitrateRange(19_000, 20_000, 40_000)).settled()
        assertEquals(22_000, stream.seconds(15))
        stream.bitrate.notSent()
        assertEquals(20_000, stream.bitrate.currentKbps)
        stream.second()
        assertEquals(19_000, stream.second(lost = 10))
        assertEquals(20_900, stream.seconds(17))
    }

    @Test
    fun onlyTheLatestChangeIsTakenBack() {
        val stream = FakeStream().settled()
        assertEquals(22_000, stream.seconds(15))
        stream.second()
        stream.bitrate.notSent()
        assertEquals(22_000, stream.bitrate.currentKbps)
    }

    @Test
    fun mildLossRightAfterAClimbReturnsToTheBitrateBeforeIt() {
        val stream = climbed()
        assertEquals(20_000, stream.second(lost = 5))
        assertNull(stream.seconds(60))
        assertEquals(22_000, stream.second())
    }

    @Test
    fun lossThatGoesOnAfterSteppingBackLowersTheBitrateSoon() {
        val stream = climbed()
        assertEquals(20_000, stream.second(lost = 5))
        repeat(2) { assertNull(stream.second(lost = 5)) }
        assertEquals(14_000, stream.second(lost = 5))
    }

    @Test
    fun severeLossRightAfterAClimbLowersTheBitrateAtOnce() {
        assertEquals(15_400, climbed().second(lost = 10))
    }

    @Test
    fun mildLossLongAfterAClimbLowersTheBitrate() {
        val stream = climbed()
        stream.seconds(9)
        assertEquals(15_400, stream.second(lost = 5))
    }

    @Test
    fun aStepBackThatWasNotSentIsTriedAgain() {
        val stream = climbed()
        assertEquals(20_000, stream.second(lost = 5))
        stream.bitrate.notSent()
        assertEquals(22_000, stream.bitrate.currentKbps)
        repeat(2) { assertNull(stream.second(lost = 3)) }
        assertEquals(20_000, stream.second(lost = 3))
    }

    @Test
    fun repairsWithSlowUnevenRoundTripsHoldTheBitrateUntilTheyEnd() {
        val stream = FakeStream().settled()
        repeat(60) { assertNull(stream.second(repaired = 5, roundTrip = SLOW)) }
        assertNull(stream.seconds(15))
        assertEquals(22_000, stream.second())
    }

    @Test
    fun aSpikeAmongRepairsDoesNotDelayAClimb() {
        val stream = FakeStream().settled()
        repeat(14) { second -> assertNull(stream.second(repaired = 5, roundTrip = if (second == 6) SLOW else CALM)) }
        assertEquals(22_000, stream.second(repaired = 5))
    }

    @Test
    fun oneSignOfStrainAloneDoesNotDelayAClimb() {
        val harmless = listOf(0L to SLOW, 5L to CALM, 5L to SLOW.copy(variationMs = 1), 5L to SLOW.copy(ms = 4), 5L to null)
        harmless.forEach { (repaired, roundTrip) ->
            val stream = FakeStream().settled()
            repeat(15) { stream.second(repaired = repaired, roundTrip = roundTrip) }
            assertEquals("$repaired repaired, $roundTrip", 22_000, stream.bitrate.currentKbps)
        }
    }

    @Test
    fun aRouteThatStaysSlowerDoesNotHoldTheBitrateForever() {
        val stream = FakeStream().settled()
        repeat(600) { stream.second(repaired = 5, roundTrip = SLOW) }
        assertTrue("still at ${stream.bitrate.currentKbps}", stream.bitrate.currentKbps > 20_000)
    }

    /** A stream one clean second after its climb from 20 to 22 Mbps. */
    private fun climbed() = FakeStream().settled().apply {
        assertEquals(22_000, seconds(15))
        assertNull(second())
    }

    /** A 1440p60 stream that loses frames when told to, or whenever its bitrate is above [limitKbps]. */
    private class FakeStream(
        private val limitKbps: Int = Int.MAX_VALUE,
        firstCount: Long = 0,
        range: BitrateRange = autoBitrateRange(2560, 1440, 60),
    ) {
        val bitrate = AutoBitrate(range, fps = 60)
        var nowMs = 5_000L
            private set
        private var stats = ReceiveStats(firstCount, firstCount, firstCount, firstCount, firstCount)

        init {
            bitrate.sample(stats, nowMs)
        }

        fun settled() = apply { repeat(2) { second() } }

        fun seconds(count: Int): Int? = (1..count).mapNotNull { second() }.lastOrNull()

        fun second(
            lost: Long = 0,
            repaired: Long = 0,
            frames: Long = 60,
            usage: Double = 0.8,
            roundTrip: RoundTrip? = CALM,
        ): Int? {
            nowMs += 1_000
            val framesLost = if (bitrate.currentKbps > limitKbps) 10 else lost
            val bytes = (bitrate.currentKbps * usage * 1000 / 8).toLong()
            stats = ReceiveStats(
                wrap(stats.frames + frames), wrap(stats.framesLost + framesLost), wrap(stats.packets + 2_400),
                wrap(stats.packetsRepaired + repaired), wrap(stats.bytes + bytes),
            )
            return bitrate.sample(stats, nowMs, roundTrip)
        }

        private fun wrap(count: Long) = count % COUNTER_SIZE
    }
}
