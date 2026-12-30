package com.garulf.overwatch.http

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.CountDownLatch
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

private const val SOCKET_TIMEOUT_MS = 5_000
private const val AFTER_REPLY_DRAIN_TIMEOUT_MS = 1_000
private const val MAX_HEADER_BYTES = 16 * 1024
private const val MAX_DRAIN_BYTES = 16L * 1024 * 1024

private val EVENT_STREAM_HEAD = (
    "HTTP/1.1 200 OK\r\n" +
        "Content-Type: text/event-stream\r\n" +
        "Cache-Control: no-store\r\n" +
        "Connection: close\r\n\r\n"
    ).toByteArray(Charsets.ISO_8859_1)

private class BadRequest(message: String) : Exception(message)

internal class LocalHttpServer(
    private val route: (Request, InputStream) -> Reply,
    private val maxWorkers: Int = 4,
    private val queueSize: Int = 4,
    private val requestDeadlineMs: Long = 20_000,
    private val maxStreams: Int = 4,
    private val heartbeatMs: Long = 15_000,
) {
    private var socket: ServerSocket? = null

    internal val openSocketCount: Int get() = open.size

    internal val listeningSocket: ServerSocket? get() = socket

    @Volatile
    var stopped = false
        private set
    private val open: MutableSet<Socket> = ConcurrentHashMap.newKeySet()
    private val streams = ArrayDeque<SocketEventSink>()
    private val workers = ThreadPoolExecutor(
        maxWorkers,
        maxWorkers,
        0L,
        TimeUnit.MILLISECONDS,
        ArrayBlockingQueue(queueSize),
        { Thread(it, "share-worker").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy(),
    )
    private val watchdog = Executors.newSingleThreadScheduledExecutor {
        Thread(it, "share-watchdog").apply { isDaemon = true }
    }

    @Synchronized
    fun start(port: Int = 0, address: InetAddress? = null): Int {
        check(socket == null && !stopped) { "already started" }
        val bound = ServerSocket()
        try {
            bound.reuseAddress = true
            bound.bind(InetSocketAddress(address, port))
        } catch (e: IOException) {
            bound.close()
            throw e
        }
        socket = bound
        Thread({ acceptLoop(bound) }, "share-accept").apply { isDaemon = true }.start()
        return bound.localPort
    }

    @Synchronized
    fun stop() {
        stopped = true
        socket?.close()
        socket = null
        open.forEach { closeQuietly(it) }
        closeAllStreams()
        workers.shutdownNow()
        watchdog.shutdownNow()
    }

    private fun acceptLoop(bound: ServerSocket) {
        while (!bound.isClosed) {
            val client = try {
                bound.accept()
            } catch (_: IOException) {
                return
            }
            admit(client)
        }
    }

    private fun admit(client: Socket) {
        open += client
        try {
            val deadline = watchdog.schedule({ closeQuietly(client) }, requestDeadlineMs, TimeUnit.MILLISECONDS)
            workers.execute { serve(client, deadline) }
        } catch (_: RejectedExecutionException) {
            closeQuietly(client)
        }
    }

    private fun closeQuietly(client: Socket) {
        open -= client
        try {
            client.close()
        } catch (_: IOException) {
        }
    }

    private fun serve(client: Socket, deadline: ScheduledFuture<*>) {
        var handedOff = false
        try {
            client.soTimeout = SOCKET_TIMEOUT_MS
            val input = BufferedInputStream(client.getInputStream())
            val reply = try {
                val request = readHead(input, client.inetAddress) ?: throw BadRequest("bad request line")
                route(request, input)
            } catch (e: BadRequest) {
                Reply(Response(400, "Bad request"), 0)
            } catch (e: IOException) {
                throw e
            } catch (e: Exception) {
                Reply(Response(500, "Something went wrong."), 0)
            } catch (e: OutOfMemoryError) {
                Reply(Response(500, "Something went wrong."), 0)
            }
            val streamOpener = reply.stream
            if (streamOpener != null) {
                deadline.cancel(false)
                startStream(client, streamOpener)
                handedOff = true
                return
            }
            client.getOutputStream().apply {
                write(reply.response.toBytes())
                flush()
            }
            client.soTimeout = AFTER_REPLY_DRAIN_TIMEOUT_MS
            drain(input, minOf(reply.unreadBody, MAX_DRAIN_BYTES))
        } catch (_: IOException) {
        } finally {
            if (!handedOff) closeQuietly(client)
        }
    }

    private fun startStream(client: Socket, open: (EventSink) -> Unit) {
        client.soTimeout = 0
        client.keepAlive = true
        val output = client.getOutputStream()
        output.write(EVENT_STREAM_HEAD)
        output.flush()
        val sink = SocketEventSink(output, { closeQuietly(client) }, { synchronized(streams) { streams -= it } })
        val evicted = synchronized(streams) {
            streams += sink
            if (streams.size > maxStreams) streams.removeFirst() else null
        }
        evicted?.close()
        if (stopped) {
            sink.close()
            return
        }
        try {
            Thread({ runStream(sink, open) }, "share-stream").apply { isDaemon = true }.start()
        } catch (e: Throwable) {
            sink.close()
            throw e
        }
    }

    private fun runStream(sink: SocketEventSink, open: (EventSink) -> Unit) {
        val ended = CountDownLatch(1)
        sink.onClose { ended.countDown() }
        try {
            open(sink)
        } catch (_: Throwable) {
            sink.close()
        }
        while (!ended.await(heartbeatMs, TimeUnit.MILLISECONDS)) {
            if (!sink.sendHeartbeat()) return
        }
    }

    private fun closeAllStreams() {
        val all = synchronized(streams) { streams.toList() }
        all.forEach { it.close() }
    }

    class Reply(
        val response: Response,
        val unreadBody: Long,
        val stream: ((EventSink) -> Unit)? = null,
    ) {
        companion object {
            /** [open] must register the sink and return promptly; heartbeats start after it returns. */
            fun events(open: (EventSink) -> Unit): Reply = Reply(Response(200, ""), 0, open)
        }
    }

    private fun readHead(input: InputStream, remote: InetAddress?): Request? {
        val requestLine = readLine(input) ?: return null
        val parts = requestLine.split(' ')
        if (parts.size < 2) return null
        val headers = mutableMapOf<String, String>()
        var headerBytes = 0
        while (true) {
            val line = readLine(input) ?: return null
            if (line.isEmpty()) break
            headerBytes += line.length
            if (headerBytes > MAX_HEADER_BYTES) return null
            val colon = line.indexOf(':')
            if (colon > 0) headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
        }
        val target = parts[1]
        return Request(parts[0], target.substringBefore('?').decoded(), parseQuery(target.substringAfter('?', "")), headers, remote)
    }

    private fun String.decoded(): String =
        try {
            URLDecoder.decode(this, "UTF-8")
        } catch (e: IllegalArgumentException) {
            throw BadRequest("bad escape")
        }

    private fun readLine(input: InputStream): String? {
        val out = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (out.size() == 0) null else out.toString(Charsets.ISO_8859_1)
            if (b == '\n'.code) return out.toString(Charsets.ISO_8859_1).trimEnd('\r')
            out.write(b)
            if (out.size() > MAX_HEADER_BYTES) return null
        }
    }

    fun readExactly(input: InputStream, length: Int): ByteArrayOutputStream {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var remaining = length
        while (remaining > 0) {
            val n = input.read(buffer, 0, minOf(buffer.size, remaining))
            if (n < 0) throw IOException("body ended early")
            out.write(buffer, 0, n)
            remaining -= n
        }
        return out
    }

    private fun drain(input: InputStream, length: Long) {
        val buffer = ByteArray(8192)
        var remaining = length
        while (remaining > 0) {
            val n = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (n < 0) return
            remaining -= n
        }
    }

    private fun parseQuery(raw: String): Map<String, String> =
        raw.split('&').filter { it.isNotEmpty() }.associate {
            it.substringBefore('=').decoded() to it.substringAfter('=', "").decoded()
        }

    class Request(
        val method: String,
        val path: String,
        val query: Map<String, String>,
        val headers: Map<String, String>,
        val remote: InetAddress? = null,
    )

    class Response(
        val status: Int,
        private val payload: ByteArray,
        val contentType: String,
        val extraHeaders: Map<String, String> = emptyMap(),
    ) {
        constructor(
            status: Int,
            body: String,
            contentType: String = "text/plain; charset=utf-8",
            extraHeaders: Map<String, String> = emptyMap(),
        ) : this(status, body.encodeToByteArray(), contentType, extraHeaders)

        val body: String get() = payload.decodeToString()

        fun toBytes(): ByteArray {
            val head = buildString {
                append("HTTP/1.1 $status ${reason(status)}\r\n")
                append("Content-Type: $contentType\r\n")
                append("Content-Length: ${payload.size}\r\n")
                append("Cache-Control: no-store\r\n")
                append("Connection: close\r\n")
                extraHeaders.forEach { (k, v) -> append("$k: $v\r\n") }
                append("\r\n")
            }
            return head.toByteArray(Charsets.ISO_8859_1) + payload
        }

        private fun reason(status: Int) = when (status) {
            200 -> "OK"
            202 -> "Accepted"
            400 -> "Bad Request"
            411 -> "Length Required"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            409 -> "Conflict"
            410 -> "Gone"
            413 -> "Payload Too Large"
            421 -> "Misdirected Request"
            423 -> "Locked"
            500 -> "Internal Server Error"
            503 -> "Service Unavailable"
            else -> "Error"
        }
    }
}
