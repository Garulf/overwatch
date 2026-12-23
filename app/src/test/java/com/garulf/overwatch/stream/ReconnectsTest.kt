package com.garulf.overwatch.stream

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReconnectsTest {
    private val reconnects = Reconnects()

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
