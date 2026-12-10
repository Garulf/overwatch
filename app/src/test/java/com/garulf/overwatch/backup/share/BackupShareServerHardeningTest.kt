package com.garulf.overwatch.backup.share

import java.io.IOException
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackupShareServerHardeningTest {
    private val code = "424242"
    private val uploads = mutableListOf<String>()
    private var servers = mutableListOf<BackupShareServer>()

    private fun start(
        backupText: suspend () -> String = { "{}" },
        maxWorkers: Int = 4,
        queueSize: Int = 4,
        deadlineMs: Long = 20_000,
    ): Int {
        val server = BackupShareServer(
            gate = ShareGate(code),
            backupText = backupText,
            fileName = { "b.json" },
            onUpload = { synchronized(uploads) { uploads += it } },
            maxWorkers = maxWorkers,
            queueSize = queueSize,
            requestDeadlineMs = deadlineMs,
        )
        servers += server
        return server.start()
    }

    @After
    fun tearDown() = servers.forEach { it.stop() }

    private fun get(port: Int, target: String) =
        statusLine(rawExchange(port, "GET $target HTTP/1.1\r\nHost: x\r\n\r\n"))

    @Test
    fun malformedEscapesGive400AndServerSurvives() {
        val port = start()
        assertTrue(get(port, "/?a=%").contains(" 400 "))
        assertTrue(get(port, "/backup?code=%zz").contains(" 400 "))
        assertTrue(get(port, "/%").contains(" 400 "))
        assertTrue(get(port, "/").contains(" 200 "))
    }

    @Test
    fun malformedRequestLineGives400AndServerSurvives() {
        val port = start()
        assertTrue(statusLine(rawExchange(port, "GARBAGE\r\n\r\n")).contains(" 400 "))
        assertTrue(get(port, "/").contains(" 200 "))
    }

    @Test
    fun backupTextThrowingGives500AndServerSurvives() {
        val port = start(backupText = { throw IllegalStateException("boom") })
        assertTrue(get(port, "/backup?code=$code").contains(" 500 "))
        assertTrue(get(port, "/").contains(" 200 "))
    }

    @Test
    fun blankAndMalformedCodesDoNotCountTowardLockout() {
        val port = start()
        repeat(6) {
            assertTrue(get(port, "/backup").contains(" 403 "))
            assertTrue(get(port, "/backup?code=").contains(" 403 "))
            assertTrue(get(port, "/backup?code=abc").contains(" 403 "))
        }
        assertTrue(get(port, "/backup?code=$code").contains(" 200 "))
    }

    private fun post(port: Int, headers: String, body: String = ""): String =
        statusLine(
            rawExchange(
                port,
                "POST /backup HTTP/1.1\r\nHost: x\r\nX-Overwatch-Code: $code\r\n$headers\r\n$body",
            ),
        )

    @Test
    fun postWithoutUsableContentLengthIsRefused() {
        val port = start()
        assertTrue(post(port, "").contains(" 411 "))
        assertTrue(post(port, "Content-Length: abc\r\n").contains(" 400 "))
        assertTrue(post(port, "Content-Length: -5\r\n").contains(" 400 "))
        assertTrue(post(port, "Transfer-Encoding: chunked\r\n", "2\r\n{}\r\n0\r\n\r\n").contains(" 411 "))
        assertTrue(synchronized(uploads) { uploads.isEmpty() })
    }

    @Test
    fun wrongCodeOnPostIsRejectedWithoutReadingTheBody() {
        val port = start()
        val reply = Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 2000
            socket.getOutputStream().apply {
                write("POST /backup HTTP/1.1\r\nX-Overwatch-Code: 000000\r\nContent-Length: 1000\r\n\r\n".toByteArray())
                flush()
            }
            val buffer = ByteArray(256)
            val n = socket.getInputStream().read(buffer)
            String(buffer, 0, n)
        }
        assertTrue(reply.startsWith("HTTP/1.1 403"))
    }

    @Test
    fun stopDuringSlowRequestClosesItAndNoCallbackFires() {
        val port = start()
        val socket = Socket("127.0.0.1", port).apply { soTimeout = 3000 }
        socket.getOutputStream().apply {
            write("POST /backup HTTP/1.1\r\nX-Overwatch-Code: $code\r\nContent-Length: 20\r\n\r\n{\"a\"".toByteArray())
            flush()
        }
        Thread.sleep(200)
        servers.single().stop()
        val closed = try {
            socket.getInputStream().read() == -1
        } catch (_: SocketTimeoutException) {
            false
        } catch (_: IOException) {
            true
        }
        try {
            socket.getOutputStream().apply { write("0123456789012345".toByteArray()); flush() }
        } catch (_: IOException) {
        }
        socket.close()
        assertTrue("slow request still open after stop", closed)
        Thread.sleep(200)
        assertTrue(synchronized(uploads) { uploads.isEmpty() })
    }

    @Test
    fun idleConnectionsDoNotBlockLaterRequests() {
        val port = start(maxWorkers = 2, queueSize = 1, deadlineMs = 500)
        val idle = List(8) { Socket("127.0.0.1", port).apply { soTimeout = 5_000 } }
        idle.forEach { assertServerClosed(it) }
        idle.forEach { it.close() }
        assertEquals("HTTP/1.1 200 OK", getWhenAnswering(port))
    }

    private fun assertServerClosed(socket: Socket) {
        try {
            socket.getInputStream().read()
        } catch (_: SocketTimeoutException) {
            fail("idle connection was not closed by the server deadline")
        } catch (_: SocketException) {
        }
    }

    private fun getWhenAnswering(port: Int): String {
        val giveUpAt = System.nanoTime() + 5_000_000_000L
        while (true) {
            try {
                val status = get(port, "/")
                if (status == "HTTP/1.1 200 OK" || System.nanoTime() > giveUpAt) return status
            } catch (e: IOException) {
                if (System.nanoTime() > giveUpAt) throw e
            }
            Thread.sleep(50)
        }
    }
}
