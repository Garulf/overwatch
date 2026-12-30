package com.garulf.overwatch.plex.companion

import com.garulf.overwatch.http.LocalHttpServer.Reply
import com.garulf.overwatch.http.LocalHttpServer.Request
import com.garulf.overwatch.http.LocalHttpServer.Response
import com.garulf.overwatch.http.await
import com.garulf.overwatch.plex.player.BuiltInState
import java.io.IOException
import java.net.Inet4Address
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody

private const val IDENTIFIER = "X-Plex-Client-Identifier"
private const val XML = "application/xml; charset=utf-8"

internal class CompanionRoutes(
    private val scope: CoroutineScope,
    private val identity: CompanionIdentity,
    private val server: String,
    private val serverUris: List<String>,
    private val current: () -> BuiltInState?,
    private val execute: suspend (PlaybackCommand) -> Boolean,
) {
    private val subscribers = mutableMapOf<String, Job>()
    private val commands = linkedMapOf<String, Long>()
    private val callbacks by lazy {
        OkHttpClient.Builder().proxy(Proxy.NO_PROXY).followRedirects(false)
            .callTimeout(3, TimeUnit.SECONDS).build()
    }

    fun handle(request: Request): Reply {
        val peer = request.remote as? Inet4Address
        if (peer == null || !peer.isSiteLocalAddress || !scope.isActive) return Reply(Response(403, ""), 0)
        val headers = mutableMapOf(IDENTIFIER to identity.id)
        fun reply(status: Int, body: String = "") = Reply(Response(status, body, XML, headers), 0)
        val origin = request.headers["origin"]
        if (origin != null) {
            if (!allowedOrigin(origin)) return reply(403)
            headers["Access-Control-Allow-Origin"] = origin
            headers["Access-Control-Expose-Headers"] = IDENTIFIER
            headers["Access-Control-Allow-Headers"] = "*"
            headers["Access-Control-Allow-Methods"] = "GET, OPTIONS"
            headers["Access-Control-Allow-Private-Network"] = "true"
        }
        if (request.method == "OPTIONS") return reply(200)
        if (request.method != "GET") return reply(400)
        fun field(name: String) = request.headers[name.lowercase()] ?: request.query[name]
        if (field("X-Plex-Target-Client-Identifier")?.let { it != identity.id } == true) return reply(404)
        if (request.path == "/resources") return reply(200, identity.resources())
        val client = field(IDENTIFIER)?.takeIf { it.isNotBlank() && it.length <= 128 } ?: return reply(400)
        if (origin == null && "sec-fetch-mode" in request.headers && IDENTIFIER.lowercase() !in request.headers) return reply(403)
        val params = request.query
        val command = params["commandID"]?.toLongOrNull()
        when (request.path) {
            "/player/timeline/poll" -> {
                remember(client, command)
                if (params["wait"] == "1") runBlocking { delay(1000) }
                return reply(200, snapshot(client))
            }
            "/player/timeline/subscribe" -> {
                val port = params["port"]?.toIntOrNull()?.takeIf { it in 1024..65535 } ?: return reply(400)
                val protocol = params["protocol"] ?: "http"
                if (protocol != "http" && protocol != "https") return reply(400)
                val url = HttpUrl.Builder().scheme(protocol).host(peer.hostAddress!!).port(port)
                    .addPathSegments(":/timeline").build()
                if (!subscribe(client, url, command)) return reply(503)
            }
            "/player/timeline/unsubscribe" -> synchronized(subscribers) { subscribers.remove(client)?.cancel() }
            else -> {
                val action = playbackCommand(request.path, params, server) ?: return reply(400)
                if (!runBlocking { execute(action) }) return reply(409)
                remember(client, command)
            }
        }
        return reply(200)
    }

    private fun allowedOrigin(origin: String): Boolean {
        if (origin == "https://app.plex.tv") return true
        val source = origin.toHttpUrlOrNull() ?: return false
        return serverUris.any { uri ->
            val configured = uri.toHttpUrlOrNull() ?: return@any false
            source.host == configured.host && source.port == configured.port && source.scheme == configured.scheme
        }
    }

    @Synchronized
    private fun remember(client: String, id: Long?) {
        if (id == null) return
        commands[client] = id
        if (commands.size > 64) commands.remove(commands.keys.first())
    }

    private fun snapshot(client: String) = timeline(server, current(), synchronized(this) { commands[client] ?: 0L })

    private fun subscribe(client: String, url: HttpUrl, command: Long?): Boolean = synchronized(subscribers) {
        subscribers[client]?.cancel()
        if (subscribers.size >= 8 && client !in subscribers) return false
        remember(client, command)
        val job = scope.launch {
            withTimeoutOrNull(90_000L) {
                while (isActive) {
                    val post = okhttp3.Request.Builder().url(url).header(IDENTIFIER, identity.id)
                        .post(snapshot(client).toRequestBody(XML.toMediaType())).build()
                    try {
                        callbacks.newCall(post).await().close()
                    } catch (_: IOException) {
                        // A controller can renew its subscription when it reconnects.
                        break
                    }
                    delay(1000)
                }
            }
        }
        subscribers[client] = job
        job.invokeOnCompletion { synchronized(subscribers) { subscribers.remove(client, job) } }
        true
    }
}
