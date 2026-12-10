package com.garulf.overwatch.backup.share

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking

private const val SOCKET_TIMEOUT_MS = 5_000
private const val AFTER_REPLY_DRAIN_TIMEOUT_MS = 1_000
private const val MAX_HEADER_BYTES = 16 * 1024
private const val MAX_DRAIN_BYTES = 16L * 1024 * 1024
private const val CODE_HEADER = "x-overwatch-code"

private class BadRequest(message: String) : Exception(message)

class BackupShareServer(
    private val gate: ShareGate,
    private val backupText: suspend () -> String,
    private val fileName: () -> String,
    private val onUpload: (String) -> Unit,
    private val onChannels: (String) -> Unit = {},
    private val onDownload: () -> Unit = {},
    private val maxUploadBytes: Int = 1_048_576,
    private val maxWorkers: Int = 4,
    private val queueSize: Int = 4,
    private val requestDeadlineMs: Long = 20_000,
) {
    private var socket: ServerSocket? = null

    internal val listeningSocket: ServerSocket? get() = socket

    @Volatile
    private var stopped = false
    private val open: MutableSet<Socket> = ConcurrentHashMap.newKeySet()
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
    fun start(port: Int = 0): Int {
        check(socket == null && !stopped) { "already started" }
        val bound = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(port))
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
            watchdog.schedule({ closeQuietly(client) }, requestDeadlineMs, TimeUnit.MILLISECONDS)
            workers.execute { serve(client) }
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

    private fun serve(client: Socket) {
        try {
            client.soTimeout = SOCKET_TIMEOUT_MS
            val input = BufferedInputStream(client.getInputStream())
            val reply = try {
                val request = readHead(input) ?: throw BadRequest("bad request line")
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
            client.getOutputStream().apply {
                write(reply.response.toBytes())
                flush()
            }
            client.soTimeout = AFTER_REPLY_DRAIN_TIMEOUT_MS
            drain(input, minOf(reply.unreadBody, MAX_DRAIN_BYTES))
        } catch (_: IOException) {
        } finally {
            closeQuietly(client)
        }
    }

    private class Reply(val response: Response, val unreadBody: Long)

    private fun route(request: Request, input: InputStream): Reply = when {
        request.method == "GET" && request.path == "/" ->
            Reply(Response(200, SHARE_PAGE_HTML, "text/html; charset=utf-8"), 0)
        request.method == "GET" && request.path == "/backup" ->
            Reply(download(request.query["code"].orEmpty()), 0)
        request.method == "POST" && request.path == "/backup" ->
            receive(request, input, onUpload, "Check the TV to finish the import.")
        request.method == "POST" && request.path == "/channels" ->
            receive(request, input, onChannels, "Check the TV to add the channels.")
        else -> Reply(Response(404, "Not found"), 0)
    }

    private fun download(code: String): Response = rejection(code) ?: run {
        val text = runBlocking { backupText() }
        if (stopped) return@run Response(503, "Sharing stopped.")
        onDownload()
        Response(
            200,
            text,
            "application/json; charset=utf-8",
            mapOf("Content-Disposition" to "attachment; filename=\"${fileName()}\""),
        )
    }

    private fun receive(request: Request, input: InputStream, sink: (String) -> Unit, accepted: String): Reply {
        val declared = request.headers["content-length"]
        val length = declared?.toLongOrNull()
        val unread = length?.takeIf { it > 0 } ?: 0L
        val gated = rejection(request.headers[CODE_HEADER].orEmpty())
        return when {
            gated != null -> Reply(gated, unread)
            request.headers.containsKey("transfer-encoding") -> Reply(Response(411, "Length required."), 0)
            declared == null -> Reply(Response(411, "Length required."), 0)
            length == null || length < 0 -> Reply(Response(400, "Bad request"), 0)
            length > maxUploadBytes -> Reply(Response(413, "That file is too large."), length)
            else -> {
                val body = readExactly(input, length.toInt()).toString(Charsets.UTF_8)
                if (stopped) {
                    Reply(Response(503, "Sharing stopped."), 0)
                } else {
                    sink(body)
                    Reply(Response(202, accepted), 0)
                }
            }
        }
    }

    private fun rejection(code: String): Response? = when (gate.check(code)) {
        GateResult.OK -> null
        GateResult.WRONG -> Response(403, "Wrong code.")
        GateResult.LOCKED -> Response(423, "Too many wrong codes. Close the share screen on the TV and open it again.")
    }

    private fun readHead(input: InputStream): Request? {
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
        return Request(parts[0], target.substringBefore('?').decoded(), parseQuery(target.substringAfter('?', "")), headers)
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

    private fun readExactly(input: InputStream, length: Int): ByteArrayOutputStream {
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

    private class Request(
        val method: String,
        val path: String,
        val query: Map<String, String>,
        val headers: Map<String, String>,
    )

    private class Response(
        val status: Int,
        val body: String,
        val contentType: String = "text/plain; charset=utf-8",
        val extraHeaders: Map<String, String> = emptyMap(),
    ) {
        fun toBytes(): ByteArray {
            val payload = body.toByteArray(Charsets.UTF_8)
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
            403 -> "Forbidden"
            404 -> "Not Found"
            413 -> "Payload Too Large"
            423 -> "Locked"
            503 -> "Service Unavailable"
            else -> "Error"
        }
    }
}
