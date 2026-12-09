package com.garulf.overwatch.backup.share

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.util.concurrent.Executors
import kotlinx.coroutines.runBlocking

private const val SOCKET_TIMEOUT_MS = 10_000
private const val MAX_HEADER_BYTES = 16 * 1024
private const val MAX_DRAIN_BYTES = 16L * 1024 * 1024
private const val CODE_HEADER = "x-overwatch-code"

class BackupShareServer(
    private val gate: ShareGate,
    private val backupText: suspend () -> String,
    private val fileName: () -> String,
    private val onUpload: (String) -> Unit,
    private val onDownload: () -> Unit = {},
    private val maxUploadBytes: Int = 1_048_576,
) {
    private var socket: ServerSocket? = null
    private val workers = Executors.newCachedThreadPool { Thread(it, "share-worker").apply { isDaemon = true } }

    @Synchronized
    fun start(port: Int = 0): Int {
        check(socket == null) { "already started" }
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
        socket?.close()
        socket = null
        workers.shutdownNow()
    }

    private fun acceptLoop(bound: ServerSocket) {
        while (!bound.isClosed) {
            val client = try {
                bound.accept()
            } catch (_: IOException) {
                return
            }
            try {
                workers.execute { serve(client) }
            } catch (_: java.util.concurrent.RejectedExecutionException) {
                client.close()
                return
            }
        }
    }

    private fun serve(client: Socket) {
        client.use {
            try {
                it.soTimeout = SOCKET_TIMEOUT_MS
                val input = BufferedInputStream(it.getInputStream())
                val response = readRequest(input)?.let(::route) ?: Response(400, "Bad request")
                it.getOutputStream().apply {
                    write(response.toBytes())
                    flush()
                }
            } catch (_: SocketTimeoutException) {
            } catch (_: IOException) {
            }
        }
    }

    private fun route(request: Request): Response = when {
        request.method == "GET" && request.path == "/" -> Response(200, SHARE_PAGE_HTML, "text/html; charset=utf-8")
        request.method == "GET" && request.path == "/backup" -> download(request.query["code"].orEmpty())
        request.method == "POST" && request.path == "/backup" -> upload(request)
        else -> Response(404, "Not found")
    }

    private fun download(code: String): Response = guarded(code) {
        val text = runBlocking { backupText() }
        onDownload()
        Response(
            200,
            text,
            "application/json; charset=utf-8",
            mapOf("Content-Disposition" to "attachment; filename=\"${fileName()}\""),
        )
    }

    private fun upload(request: Request): Response = guarded(request.headers[CODE_HEADER].orEmpty()) {
        when {
            request.bodyTooLarge -> Response(413, "That file is too large.")
            else -> {
                onUpload(request.body)
                Response(202, "Check the TV to finish the import.")
            }
        }
    }

    private fun guarded(code: String, allowed: () -> Response): Response = when (gate.check(code)) {
        GateResult.OK -> allowed()
        GateResult.WRONG -> Response(403, "Wrong code.")
        GateResult.LOCKED -> Response(423, "Too many wrong codes. Close the share screen on the TV and open it again.")
    }

    private fun readRequest(input: InputStream): Request? {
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
        val path = target.substringBefore('?')
        val query = parseQuery(target.substringAfter('?', ""))
        val length = headers["content-length"]?.toLongOrNull() ?: 0L
        if (length < 0) return null
        val tooLarge = length > maxUploadBytes
        val body = if (tooLarge) {
            drain(input, minOf(length, MAX_DRAIN_BYTES))
            ""
        } else {
            readExactly(input, length.toInt()).toString(Charsets.UTF_8)
        }
        return Request(parts[0], path, query, headers, body, tooLarge)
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
        val out = ByteArrayOutputStream(length)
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
            URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
        }

    private class Request(
        val method: String,
        val path: String,
        val query: Map<String, String>,
        val headers: Map<String, String>,
        val body: String,
        val bodyTooLarge: Boolean,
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
            403 -> "Forbidden"
            404 -> "Not Found"
            413 -> "Payload Too Large"
            423 -> "Locked"
            else -> "Error"
        }
    }
}
