package com.garulf.overwatch.http

import com.garulf.overwatch.http.LocalHttpServer.Reply
import com.garulf.overwatch.http.LocalHttpServer.Response
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalHttpServerEventsTest {
    private val sinks = CopyOnWriteArrayList<EventSink>()
    private val sockets = mutableListOf<Socket>()
    private var server: LocalHttpServer? = null

    @After
    fun tearDown() {
        sockets.forEach { runCatching { it.close() } }
        server?.stop()
    }

    private fun start(
        maxWorkers: Int = 4,
        deadlineMs: Long = 20_000,
        heartbeatMs: Long = 15_000,
        maxStreams: Int = 4,
        onOpen: (EventSink) -> Unit = {},
    ): Int {
        val s = LocalHttpServer(
            route = { request, _ ->
                if (request.path == "/events") {
                    Reply.events { sink ->
                        sinks += sink
                        onOpen(sink)
                    }
                } else {
                    Reply(Response(200, "plain"), 0)
                }
            },
            maxWorkers = maxWorkers,
            requestDeadlineMs = deadlineMs,
            maxStreams = maxStreams,
            heartbeatMs = heartbeatMs,
        )
        server = s
        return s.start()
    }

    private fun connect(port: Int, path: String = "/events"): BufferedReader {
        val socket = Socket("127.0.0.1", port)
        socket.soTimeout = 3000
        sockets += socket
        socket.getOutputStream().apply {
            write("GET $path HTTP/1.1\r\nHost: x\r\n\r\n".toByteArray())
            flush()
        }
        return BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
    }

    private fun BufferedReader.skipHead(): List<String> {
        val head = mutableListOf<String>()
        while (true) {
            val line = readLine() ?: return head
            if (line.isEmpty()) return head
            head += line
        }
    }

    private fun waitForSinks(count: Int) {
        val deadline = System.currentTimeMillis() + 3000
        while (sinks.size < count && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertEquals(count, sinks.size)
    }

    @Test
    fun streamDeliversEvents() {
        val port = start()
        val reader = connect(port)
        val head = reader.skipHead()
        assertEquals("HTTP/1.1 200 OK", head.first())
        assertTrue(head.any { it.equals("Content-Type: text/event-stream", ignoreCase = true) })
        assertTrue(head.any { it.equals("Cache-Control: no-store", ignoreCase = true) })
        assertFalse(head.any { it.startsWith("Content-Length", ignoreCase = true) })
        waitForSinks(1)
        assertTrue(sinks[0].send("state", """{"r":1}"""))
        assertEquals("event: state", reader.readLine())
        assertEquals("""data: {"r":1}""", reader.readLine())
        assertEquals("", reader.readLine())
    }

    @Test
    fun dataWithNewlinesBecomesSeveralDataLines() {
        val port = start()
        val reader = connect(port)
        reader.skipHead()
        waitForSinks(1)
        sinks[0].send("note", "a\nb")
        assertEquals("event: note", reader.readLine())
        assertEquals("data: a", reader.readLine())
        assertEquals("data: b", reader.readLine())
        assertEquals("", reader.readLine())
    }

    @Test
    fun fifthStreamClosesOldest() {
        val port = start()
        val first = connect(port)
        first.skipHead()
        waitForSinks(1)
        val others = (1..4).map { connect(port).also { r -> r.skipHead() } }
        waitForSinks(5)
        assertEquals(-1, first.read())
        assertFalse(sinks[0].isOpen())
        assertTrue(sinks[4].isOpen())
        assertEquals(4, others.size)
        (1..4).forEach { assertTrue(sinks[it].isOpen()) }
    }

    @Test
    fun heartbeatArrives() {
        val port = start(heartbeatMs = 50)
        val reader = connect(port)
        reader.skipHead()
        assertEquals(": hb", reader.readLine())
        assertEquals("", reader.readLine())
    }

    @Test
    fun streamIgnoresRequestDeadline() {
        val port = start(deadlineMs = 100)
        connect(port, "/plain").readLine()
        val reader = connect(port)
        reader.skipHead()
        waitForSinks(1)
        Thread.sleep(300)
        assertTrue(sinks[0].send("late", "1"))
        assertEquals("event: late", reader.readLine())
    }

    @Test
    fun streamEndsWhenServerStops() {
        val port = start()
        val reader = connect(port)
        reader.skipHead()
        waitForSinks(1)
        val closed = CountDownLatch(1)
        sinks[0].onClose { closed.countDown() }
        server!!.stop()
        assertEquals(-1, reader.read())
        assertTrue(closed.await(3, TimeUnit.SECONDS))
    }

    @Test
    fun sendReturnsFalseAfterClientCloses() {
        val port = start()
        val reader = connect(port)
        reader.skipHead()
        waitForSinks(1)
        sockets.forEach { it.close() }
        val deadline = System.currentTimeMillis() + 3000
        var alive = true
        while (alive && System.currentTimeMillis() < deadline) {
            alive = sinks[0].send("x", "y")
            Thread.sleep(20)
        }
        assertFalse(alive)
        assertFalse(sinks[0].isOpen())
    }

    @Test
    fun resetDuringStreamStartDoesNotLeakTheSocket() {
        val port = start()
        repeat(5) {
            val socket = Socket("127.0.0.1", port)
            socket.setSoLinger(true, 0)
            socket.getOutputStream().apply {
                write("GET /events HTTP/1.1\r\nHost: x\r\n\r\n".toByteArray())
                flush()
            }
            socket.close()
        }
        val deadline = System.currentTimeMillis() + 5000
        while (server!!.openSocketCount > 0 && System.currentTimeMillis() < deadline) {
            sinks.forEach { it.send("x", "y") }
            Thread.sleep(20)
        }
        assertEquals(0, server!!.openSocketCount)
    }

    @Test
    fun streamsDoNotUseWorkers() {
        val port = start(maxWorkers = 1)
        repeat(4) { connect(port).skipHead() }
        waitForSinks(4)
        val reader = connect(port, "/plain")
        assertEquals("HTTP/1.1 200 OK", reader.readLine())
    }
}
