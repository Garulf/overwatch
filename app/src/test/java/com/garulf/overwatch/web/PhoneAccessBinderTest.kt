package com.garulf.overwatch.web

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneAccessBinderTest {
    private val busy = mutableSetOf<Int>()
    private val events = mutableListOf<String>()
    private val published = mutableListOf<PhoneAccessStatus>()
    private var refuseAll = false

    private inner class FakeServer : PortServer {
        private var port: Int? = null

        override fun start(preferredPort: Int, attempts: Int): Int {
            for (candidate in preferredPort until preferredPort + attempts) {
                if (!refuseAll && candidate !in busy) {
                    busy += candidate
                    port = candidate
                    events += "start $candidate"
                    return candidate
                }
            }
            events += "refused"
            throw IOException("No free port")
        }

        override fun stop() {
            port?.let { busy -= it }
            port = null
            events += "stop"
        }
    }

    private val binder = PhoneAccessBinder(newServer = { FakeServer() }, publish = { published += it })

    private fun running(ip: String, port: Int) = PhoneAccessStatus.Running(PhoneAccessAddress(ip, port))

    @Test
    fun sameAddressIsNoOp() {
        binder.moveTo("192.168.1.40")
        binder.moveTo("192.168.1.40")
        assertEquals(listOf("start 8754"), events)
        assertEquals(listOf<PhoneAccessStatus>(running("192.168.1.40", 8754)), published)
    }

    @Test
    fun addressChangeStopsThenBinds() {
        binder.moveTo("192.168.1.40")
        binder.moveTo("192.168.1.41")
        assertEquals(listOf("start 8754", "stop", "start 8754"), events)
        assertEquals(running("192.168.1.41", 8754), published.last())
    }

    @Test
    fun noAddressPublishesNoNetwork() {
        binder.moveTo("192.168.1.40")
        binder.moveTo(null)
        assertEquals(listOf("start 8754", "stop"), events)
        assertEquals(PhoneAccessStatus.NoNetwork, published.last())
    }

    @Test
    fun failedBindRetriesOnNextCallback() {
        refuseAll = true
        binder.moveTo("192.168.1.40")
        assertEquals(PhoneAccessStatus.NoPort, published.last())
        refuseAll = false
        binder.moveTo("192.168.1.40")
        assertEquals(running("192.168.1.40", 8754), published.last())
    }

    @Test
    fun restartKeepsPort() {
        busy += setOf(8754, 8755)
        binder.moveTo("192.168.1.40")
        assertEquals(running("192.168.1.40", 8756), published.last())
        binder.stop()
        assertEquals(PhoneAccessStatus.Starting, published.last())
        busy -= setOf(8754, 8755)
        binder.moveTo("192.168.1.40")
        assertEquals(running("192.168.1.40", 8756), published.last())
        assertEquals(listOf("start 8756", "stop", "start 8756"), events)
    }
}
