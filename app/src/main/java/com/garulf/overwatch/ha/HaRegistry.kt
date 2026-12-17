package com.garulf.overwatch.ha

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

internal data class HaRegistry(val areas: Map<String, String>, val excluded: Set<String>)

internal fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull

private const val MAX_REGISTRY_CHARS = 8 * 1024 * 1024
private const val REGISTRY_ERROR = "Could not load rooms. Check the Home Assistant WebSocket connection."

private class RegistrySocket : WebSocketListener() {
    private val messages = Channel<String>(4)

    override fun onMessage(webSocket: WebSocket, text: String) {
        if (text.length > MAX_REGISTRY_CHARS || !messages.trySend(text).isSuccess) {
            messages.close(HaFailure(REGISTRY_ERROR))
            webSocket.cancel()
        }
    }

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        messages.close(if (response == null) haConnectionFailure(t) else HaFailure(REGISTRY_ERROR))
    }

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        messages.close(HaFailure(REGISTRY_ERROR))
        webSocket.close(1000, null)
    }

    suspend fun receive(): JsonObject = Json.parseToJsonElement(messages.receive()).jsonObject
}

internal suspend fun loadHaRegistry(http: OkHttpClient, url: HttpUrl, token: String): HaRegistry =
    withTimeoutOrNull(12_000L) {
        val incoming = RegistrySocket()
        val ws = http.newWebSocket(Request.Builder().url(url).build(), incoming)
        try {
            require(incoming.receive().text("type") == "auth_required")
            ws.send(buildJsonObject { put("type", "auth"); put("access_token", token) }.toString())
            when (incoming.receive().text("type")) {
                "auth_invalid" -> throw HaFailure("Home Assistant rejected the access token.")
                "auth_ok" -> Unit
                else -> throw HaFailure(REGISTRY_ERROR)
            }
            val commands = listOf("area_registry/list", "device_registry/list", "entity_registry/list_for_display")
            commands.forEachIndexed { index, command ->
                ws.send(buildJsonObject { put("id", index + 1); put("type", "config/$command") }.toString())
            }
            val results = List(commands.size) {
                val message = incoming.receive()
                require(message.text("type") == "result" && message["success"] == JsonPrimitive(true))
                message
            }.associate { it.text("id") to it.getValue("result") }
            buildRegistry(
                results.getValue("1").jsonArray,
                results.getValue("2").jsonArray,
                results.getValue("3").jsonObject.getValue("entities").jsonArray,
            )
        } catch (_: IllegalArgumentException) {
            throw HaFailure(REGISTRY_ERROR)
        } catch (_: NoSuchElementException) {
            throw HaFailure(REGISTRY_ERROR)
        } finally {
            ws.close(1000, null)
        }
    } ?: throw HaFailure(REGISTRY_ERROR)

private fun buildRegistry(areas: JsonArray, devices: JsonArray, entities: JsonArray): HaRegistry {
    fun JsonArray.index(id: String, key: String) = mapNotNull {
        val item = it.jsonObject
        val from = item.text(id) ?: return@mapNotNull null
        val value = item.text(key) ?: return@mapNotNull null
        from to value
    }.toMap()
    val names = areas.index("area_id", "name")
    val deviceArea = devices.index("id", "area_id")
    val rooms = mutableMapOf<String, String>()
    val excluded = mutableSetOf<String>()
    for (entry in entities) {
        val entity = entry.jsonObject
        val id = entity.text("ei") ?: continue
        if (entity.text("hb") == "true" || entity.text("ec") != null) {
            excluded.add(id)
        } else {
            val area = entity.text("ai") ?: deviceArea[entity.text("di")]
            names[area]?.let { rooms[id] = it }
        }
    }
    return HaRegistry(rooms, excluded)
}
