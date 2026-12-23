package com.garulf.overwatch.stream

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class StreamConnectionsTest {
    private val stopped = CopyOnWriteArrayList<ConnectionTicket>()
    private val connections = StreamConnections { stopped += it }

    @Test
    fun `reports a start that failed`() {
        val failed = CountDownLatch(1)
        connections.start({ -1 }, failed::countDown)
        assertTrue(failed.await(10, TimeUnit.SECONDS))
    }

    @Test
    fun `a start that worked or was dropped is no failure`() {
        listOf(0, null).forEach { result ->
            val failed = CountDownLatch(1)
            connections.start({ result }, failed::countDown)
            assertFalse(failed.await(100, TimeUnit.MILLISECONDS))
        }
    }

    @Test
    fun `waits for the connection to be gone`() = runBlocking {
        assertTrue(connections.fullyStopped())
        val ticket = ConnectionTicket()
        connections.stop(ticket)
        assertTrue(connections.fullyStopped())
        assertEquals(listOf(ticket), stopped.toList())
    }
}
