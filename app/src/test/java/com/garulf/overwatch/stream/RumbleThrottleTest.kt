package com.garulf.overwatch.stream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private const val INTERVAL = 100L

class RumbleThrottleTest {
    private val throttle = RumbleThrottle(INTERVAL)
    private val strong = RumbleLevel(200, 100)
    private val weak = RumbleLevel(40, 20)

    @Test
    fun firstChangeAppliesAtOnce() {
        assertEquals(RumbleStep.Apply(strong), throttle.request(0, strong, nowMs = 1_000))
    }

    @Test
    fun stoppingAMotorThatNeverStartedDoesNothing() {
        assertEquals(RumbleStep.Ignore, throttle.request(0, RumbleLevel.OFF, nowMs = 1_000))
    }

    @Test
    fun repeatingTheAppliedLevelDoesNothing() {
        throttle.request(0, strong, nowMs = 1_000)
        assertEquals(RumbleStep.Ignore, throttle.request(0, strong, nowMs = 1_500))
    }

    @Test
    fun aChangeInsideTheIntervalWaitsForTheRest() {
        throttle.request(0, strong, nowMs = 1_000)
        assertEquals(RumbleStep.Wait(70), throttle.request(0, weak, nowMs = 1_030))
    }

    @Test
    fun onlyTheLatestWaitingLevelIsReleased() {
        throttle.request(0, strong, nowMs = 1_000)
        throttle.request(0, weak, nowMs = 1_010)
        assertEquals(RumbleStep.Ignore, throttle.request(0, RumbleLevel.OFF, nowMs = 1_020))
        assertEquals(RumbleLevel.OFF, throttle.release(0, nowMs = 1_100))
    }

    @Test
    fun returningToTheAppliedLevelCancelsTheWait() {
        throttle.request(0, strong, nowMs = 1_000)
        throttle.request(0, weak, nowMs = 1_010)
        assertEquals(RumbleStep.Ignore, throttle.request(0, strong, nowMs = 1_020))
        assertNull(throttle.release(0, nowMs = 1_100))
    }

    @Test
    fun aReleasedLevelStartsANewInterval() {
        throttle.request(0, strong, nowMs = 1_000)
        throttle.request(0, weak, nowMs = 1_010)
        throttle.release(0, nowMs = 1_100)
        assertEquals(RumbleStep.Wait(50), throttle.request(0, strong, nowMs = 1_150))
    }

    @Test
    fun aChangeAfterTheIntervalAppliesAtOnce() {
        throttle.request(0, strong, nowMs = 1_000)
        assertEquals(RumbleStep.Apply(weak), throttle.request(0, weak, nowMs = 1_100))
    }

    @Test
    fun controllersAreThrottledSeparately() {
        throttle.request(0, strong, nowMs = 1_000)
        assertEquals(RumbleStep.Apply(weak), throttle.request(1, weak, nowMs = 1_010))
    }

    @Test
    fun stoppingNamesTheControllersThatStillVibrate() {
        throttle.request(0, strong, nowMs = 1_000)
        throttle.request(1, weak, nowMs = 1_000)
        throttle.request(1, RumbleLevel.OFF, nowMs = 2_000)
        throttle.request(0, weak, nowMs = 1_010)
        assertEquals(listOf(0), throttle.stopAll())
        assertNull(throttle.release(0, nowMs = 1_100))
        assertEquals(RumbleStep.Apply(strong), throttle.request(0, strong, nowMs = 1_101))
    }

    @Test
    fun levelsUseTheAmplitudeTheVibratorReceives() {
        assertEquals(RumbleLevel(0, 255), RumbleLevel.of(0, 0xFFFF.toShort()))
        assertEquals(RumbleLevel(1, 128), RumbleLevel.of(0x00FF, 0x8000.toShort()))
        assertEquals(RumbleLevel.of(0x4000, 0), RumbleLevel.of(0x40FF, 0))
    }
}
