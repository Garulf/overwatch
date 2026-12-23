package com.garulf.overwatch.stream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class ConnectionGateTest {
    private val calls = Collections.synchronizedList(mutableListOf<String>())
    private val interrupted = CountDownLatch(1)
    private val gate = ConnectionGate(
        interruptNative = {
            calls += "interrupt"
            interrupted.countDown()
        },
        stopNative = { calls += "stop" },
    )

    @Test
    fun `a connection stopped before its start never starts`() {
        val ticket = ConnectionTicket()
        gate.stop(ticket)
        assertNull(start(ticket, "first"))
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun `a connection dropped before its stop has run never starts`() {
        val ticket = ConnectionTicket().apply { drop() }
        assertNull(start(ticket, "first"))
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun `a running connection is stopped once`() {
        val ticket = ConnectionTicket()
        assertEquals(0, start(ticket, "first"))
        repeat(2) { gate.stop(ticket) }
        assertEquals(listOf("start first", "interrupt", "stop"), calls)
    }

    @Test
    fun `a failed connection is cleaned up as well`() {
        val ticket = ConnectionTicket()
        assertEquals(-1, gate.start(ticket) { -1 })
        gate.stop(ticket)
        assertEquals(listOf("interrupt", "stop"), calls)
    }

    @Test
    fun `a start ends the connection before it, whose own late stop then leaves the new one alone`() {
        val first = ConnectionTicket()
        start(first, "first")
        start(ConnectionTicket(), "second")
        gate.stop(first)
        assertEquals(listOf("start first", "stop", "start second"), calls)
    }

    @Test
    fun `a stop cuts a connection short that is still being set up`() {
        val ticket = ConnectionTicket()
        val connecting = CountDownLatch(1)
        val starter = thread {
            gate.start(ticket) {
                connecting.countDown()
                interrupted.await(TIMEOUT_S, TimeUnit.SECONDS)
                calls += "gave up"
                -1
            }
        }
        assertTrue(connecting.await(TIMEOUT_S, TimeUnit.SECONDS))
        gate.stop(ticket)
        starter.join()
        assertEquals(listOf("interrupt", "gave up", "stop"), calls)
    }

    @Test
    fun `an interrupt the native code forgot is repeated`() {
        val ticket = ConnectionTicket()
        val connecting = CountDownLatch(1)
        val starter = thread {
            gate.start(ticket) {
                connecting.countDown()
                interrupted.await(TIMEOUT_S, TimeUnit.SECONDS)
                gate.interruptIfDropped(ticket)
                calls += "gave up"
                -1
            }
        }
        assertTrue(connecting.await(TIMEOUT_S, TimeUnit.SECONDS))
        gate.stop(ticket)
        starter.join()
        assertEquals(listOf("interrupt", "interrupt", "gave up", "stop"), calls)
    }

    @Test
    fun `a connection that is still wanted isn't interrupted`() {
        val ticket = ConnectionTicket()
        gate.start(ticket) {
            gate.interruptIfDropped(ticket)
            0
        }
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun `a call runs only while its own connection is up`() {
        val first = ConnectionTicket()
        val second = ConnectionTicket()
        assertNull(gate.whileConnected(first) { "too early" })
        start(first, "first")
        assertEquals("up", gate.whileConnected(first) { "up" })
        start(second, "second")
        assertNull(gate.whileConnected(first) { "replaced" })
        assertEquals("up", gate.whileConnected(second) { "up" })
        gate.stop(second)
        assertNull(gate.whileConnected(second) { "stopped" })
    }

    @Test
    fun `a dropped connection takes no more calls while it waits to be stopped`() {
        val ticket = ConnectionTicket()
        start(ticket, "first")
        ticket.drop()
        assertNull(gate.whileConnected(ticket) { "dropped" })
    }

    @Test
    fun `a stop waits for a call that is under way`() {
        val ticket = ConnectionTicket()
        start(ticket, "first")
        val calling = CountDownLatch(1)
        val caller = thread {
            gate.whileConnected(ticket) {
                calling.countDown()
                interrupted.await(TIMEOUT_S, TimeUnit.SECONDS)
                calls.add("call done")
            }
        }
        assertTrue(calling.await(TIMEOUT_S, TimeUnit.SECONDS))
        gate.stop(ticket)
        caller.join()
        assertEquals(listOf("start first", "interrupt", "call done", "stop"), calls)
    }

    private fun start(ticket: ConnectionTicket, name: String) = gate.start(ticket) {
        calls += "start $name"
        0
    }

    private companion object {
        const val TIMEOUT_S = 10L
    }
}
