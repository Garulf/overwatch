package com.garulf.overwatch.status

import com.garulf.overwatch.http.LocalHttpServer
import com.garulf.overwatch.http.LocalHttpServer.Reply
import com.garulf.overwatch.http.LocalHttpServer.Request
import com.garulf.overwatch.http.LocalHttpServer.Response
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

internal const val STATUS_PORT = 8092
private const val MAX_BODY = 65536
private const val MAX_ITEMS = 32

@Serializable
internal data class StatusPush(
    val id: String = "",
    val type: String,
    val title: String = "",
    val message: String = "",
    val icon: String = "",
    val color: String = "",
    val severity: String = "",
    val hideOnMedia: Boolean = false,
    val hideTitle: Boolean = false,
    val showChanges: Boolean = true,
    val timeout: Long? = null,
    val timeoutMs: Long = 0,
    val collapseToIcon: Boolean = false,
) {
    val duration: Long get() = (timeout?.coerceIn(0, 86400)?.times(1000) ?: timeoutMs)
        .let { if (it <= 0) 0 else it.coerceIn(1000, 86400000) }

    fun indicator(): Indicator {
        require(type.equals("status", ignoreCase = true))
        require(title.isNotBlank() && title.length <= 160 && id.length <= 200 && icon.length <= 256)
        val rgb = color.removePrefix("#").takeIf { it.length == 6 }?.toIntOrNull(16)
        val tint = rgb ?: when (severity.lowercase()) {
            "critical", "error" -> 0xff8079
            "warning" -> 0xffcf68
            else -> 0xffffff
        }
        return Indicator(
            id.ifBlank { UUID.randomUUID().toString() }, title, icon, tint or 0xff000000.toInt(),
            message, hideOnMedia, showChanges, !hideTitle,
        )
    }
}

internal class StatusReceiver(
    private val token: String,
    private val items: MutableStateFlow<List<Indicator>>,
    private val ring: (() -> Unit)? = null,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val timers = mutableMapOf<String, Job>()
    private val server = LocalHttpServer(::route)
    private val success = buildJsonObject { put("ok", true) }

    fun start(port: Int = STATUS_PORT) = server.start(port)

    @Synchronized
    fun stop() {
        server.stop()
        scope.cancel()
        clear()
    }

    private fun route(request: Request, input: InputStream): Reply {
        val length = request.headers["content-length"]?.toLongOrNull() ?: 0
        fun reply(code: Int, body: JsonObject, unread: Long = 0) =
            Reply(Response(code, body.toString(), "application/json; charset=utf-8"), unread)
        fun error(code: Int, text: String) = reply(code, buildJsonObject { put("error", text) }, length.coerceAtLeast(0))
        val path = request.path
        val method = request.method
        if (method == "GET" && path == "/health") return reply(200, success)
        val supplied = request.headers["x-token"].orEmpty()
        if (token.isBlank() || !MessageDigest.isEqual(token.toByteArray(), supplied.toByteArray())) {
            return error(403, "forbidden")
        }
        return when {
            method == "POST" && path == "/notify" -> {
                if (length !in 1L..MAX_BODY.toLong() || "transfer-encoding" in request.headers) return error(400, "bad length")
                val body = server.readExactly(input, length.toInt()).toString(Charsets.UTF_8)
                try {
                    val push = json.decodeFromString(StatusPush.serializer(), body)
                    if (push.type == "doorbell" && ring != null) {
                        ring.invoke()
                        return reply(200, success)
                    }
                    val item = push.indicator()
                    if (!publish(item, push)) return reply(503, buildJsonObject { put("error", "unavailable") })
                    reply(200, buildJsonObject { put("ok", true); put("id", item.id) })
                } catch (_: IllegalArgumentException) {
                    reply(400, buildJsonObject { put("error", "invalid status") })
                }
            }
            method == "GET" && path == "/active" -> reply(200, buildJsonObject {
                putJsonArray("active") {
                    items.value.forEach {
                        addJsonObject {
                            put("id", it.id)
                            put("title", it.title)
                            put("state", it.state)
                        }
                    }
                }
            })
            method == "DELETE" && path == "/active" -> {
                clear()
                reply(200, success)
            }
            method == "DELETE" && path.startsWith("/notify/") -> {
                dismiss(path.removePrefix("/notify/"))
                reply(200, success)
            }
            else -> error(404, "not found")
        }
    }

    @Synchronized
    private fun publish(item: Indicator, push: StatusPush): Boolean {
        if (server.stopped) return false
        val list = items.value.toMutableList()
        val index = list.indexOfFirst { it.id == item.id }
        if (index < 0 && list.size >= MAX_ITEMS) return false
        if (index < 0) list.add(item) else list[index] = item
        items.value = list
        timers.remove(item.id)?.cancel()
        if (push.duration > 0) {
            timers[item.id] = scope.launch {
                delay(push.duration)
                if (push.collapseToIcon) {
                    synchronized(this@StatusReceiver) {
                        if (!isActive) return@launch
                        items.value = items.value.map { if (it.id == item.id) it.copy(showTitle = false) else it }
                    }
                    delay(30_000)
                }
                synchronized(this@StatusReceiver) {
                    if (isActive) dismiss(item.id)
                }
            }
        }
        return true
    }

    @Synchronized
    private fun dismiss(id: String) {
        if (server.stopped) return
        timers.remove(id)?.cancel()
        items.value = items.value.filterNot { it.id == id }
    }

    @Synchronized
    private fun clear() {
        timers.values.forEach { it.cancel() }
        timers.clear()
        items.value = emptyList()
    }
}
