package com.garulf.overwatch.stream

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReconnectsTest {
    private val reconnects = Reconnects()

    @Test
    fun decoderFailuresMustBeCloseTogetherEvenAcrossAnEarlyPicture() {
        assertFalse(reconnects.repeatedDecoderFailure(0))
        reconnects.settled()
        assertFalse(reconnects.repeatedDecoderFailure(300_000))
        reconnects.settled()
        assertTrue(reconnects.repeatedDecoderFailure(302_000))
        assertFalse(reconnects.repeatedDecoderFailure(303_000))
    }

    @Test
    fun repeatedAttemptsShareOneDeadlineUntilVideoReturns() {
        assertNull(reconnects.remainingMs(1_000))
        assertTrue(reconnects.tryAgain(1_000))
        assertEquals(45_000L, reconnects.remainingMs(1_000))
        assertTrue(reconnects.tryAgain(40_000))
        assertEquals(6_000L, reconnects.remainingMs(40_000))
        assertEquals(0L, reconnects.remainingMs(46_100))
        reconnects.settled()
        assertNull(reconnects.remainingMs(46_100))
        reconnects.retryManually(50_000)
        assertEquals(45_000L, reconnects.remainingMs(50_000))
    }

    @Test
    fun aPictureBeforeOrAfterTheHandshakeWorks() = runTest {
        val early = FirstPicture()
        early.decoded()
        assertTrue(early.await())
        val later = FirstPicture()
        val waiting = async { later.await() }
        delay(1_000)
        assertFalse(waiting.isCompleted)
        later.decoded()
        assertTrue(waiting.await())
    }

    @Test
    fun silentAndCancelledStartsCannotCompleteALaterAttempt() = runTest {
        val old = FirstPicture()
        val waiting = async { old.await() }
        delay(1)
        old.cancel()
        old.decoded()
        waiting.join()
        assertTrue(waiting.isCancelled)
        val next = FirstPicture()
        assertFalse(next.await())
    }

    @Test
    fun resumingChecksTheOriginalPcAndGame() {
        val game = RunningGame("original", "7")
        assertTrue(game.matches("original", "original", "7"))
        assertFalse(game.matches("other", "other", "7"))
        assertFalse(game.matches("original", "other", "7"))
        assertFalse(game.matches("other", "original", "7"))
        assertFalse(game.matches("original", "original", "8"))
        assertFalse(game.matches("original", "original", null))
    }

    @Test
    fun `keeps trying one loss until the PC would have closed the game`() {
        assertTrue(reconnects.tryAgain(0))
        assertTrue(reconnects.active)
        assertTrue(reconnects.tryAgain(44_999))
        assertFalse(reconnects.tryAgain(45_000))
    }

    @Test
    fun `gives a later loss its own time`() {
        reconnects.tryAgain(0)
        reconnects.settled()
        assertFalse(reconnects.active)
        assertTrue(reconnects.tryAgain(50_000))
        assertTrue(reconnects.tryAgain(94_999))
    }

    @Test
    fun `stops when the stream keeps failing`() {
        repeat(3) {
            assertTrue(reconnects.tryAgain(it * 20_000L))
            reconnects.settled()
        }
        assertFalse(reconnects.tryAgain(60_000))
        assertFalse(reconnects.active)
        assertTrue(reconnects.tryAgain(300_000))
    }

    @Test
    fun `a dropped connection is picked up but a stream the PC ended is not`() {
        val timedOut = 110
        assertTrue(worthReconnecting(timedOut, wasStreaming = true, pickingUp = false))
        assertFalse(worthReconnecting(timedOut, wasStreaming = false, pickingUp = false))
        listOf(-102, -103, -104).forEach {
            assertFalse(worthReconnecting(it, wasStreaming = true, pickingUp = true))
        }
    }

    @Test
    fun `missing video points at a firewall unless the stream worked before`() {
        assertFalse(worthReconnecting(-100, wasStreaming = true, pickingUp = false))
        assertTrue(worthReconnecting(-100, wasStreaming = true, pickingUp = true))
    }
}
