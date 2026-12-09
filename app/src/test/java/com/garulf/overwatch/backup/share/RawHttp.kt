package com.garulf.overwatch.backup.share

import java.net.Socket

fun rawExchange(port: Int, request: String, readTimeoutMs: Int = 3000): String =
    Socket("127.0.0.1", port).use { socket ->
        socket.soTimeout = readTimeoutMs
        socket.getOutputStream().apply {
            write(request.toByteArray(Charsets.ISO_8859_1))
            flush()
        }
        socket.getInputStream().readBytes().toString(Charsets.ISO_8859_1)
    }

fun statusLine(response: String): String = response.lineSequence().firstOrNull().orEmpty()
