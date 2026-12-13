package com.garulf.overwatch.backup.share

import com.garulf.overwatch.http.LocalHttpServer
import com.garulf.overwatch.http.LocalHttpServer.Reply
import com.garulf.overwatch.http.LocalHttpServer.Request
import com.garulf.overwatch.http.LocalHttpServer.Response
import java.io.InputStream
import kotlinx.coroutines.runBlocking

private const val CODE_HEADER = "x-overwatch-code"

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
    private val server = LocalHttpServer(::route, maxWorkers, queueSize, requestDeadlineMs)
    internal val listeningSocket get() = server.listeningSocket

    fun start(port: Int = 0) = server.start(port)
    fun stop() = server.stop()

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
        if (server.stopped) return@run Response(503, "Sharing stopped.")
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
                val body = server.readExactly(input, length.toInt()).toString(Charsets.UTF_8)
                if (server.stopped) {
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
}
