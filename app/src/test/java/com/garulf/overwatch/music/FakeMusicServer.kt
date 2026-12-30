package com.garulf.overwatch.music

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest

internal const val TEST_USER = "tv"
internal const val TEST_PHRASE = "drawn-record"
private const val SESSION = "session-token"
internal const val LASTING = "lasting-token"

/** Answers like Music Assistant's HTTP API. */
internal class FakeMusicServer {
    val server = MockWebServer()
    val accepted: MutableSet<String> = ConcurrentHashMap.newKeySet()
    val calls = CopyOnWriteArrayList<Pair<String, JsonObject>>()
    val answers = mutableMapOf<String, (JsonObject) -> MockResponse>(
        "players/all" to { _ -> json("[]") },
        "auth/token/create" to { _ -> accepted += LASTING; json("\"$LASTING\"") },
    )

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = answer(request)
        }
    }

    fun answer(command: String, body: String) {
        answers[command] = { json(body) }
    }

    fun json(body: String, code: Int = 200) = MockResponse().setResponseCode(code).setBody(body)

    fun args(command: String) = calls.filter { it.first == command }.map { it.second }

    private fun answer(request: RecordedRequest): MockResponse {
        val body = request.body.readUtf8()
        val token = request.getHeader("Authorization")?.removePrefix("Bearer ").orEmpty()
        return when (request.requestUrl!!.encodedPath) {
            "/auth/login" -> if (TEST_USER in body && TEST_PHRASE in body) {
                accepted += SESSION
                json("""{"success":true,"token":"$SESSION"}""")
            } else {
                json("""{"success":false,"error":"Invalid"}""", 401)
            }
            "/auth/logout" -> if (accepted.remove(token)) json("""{"success":true}""") else MockResponse().setResponseCode(401)
            "/api" -> if (token !in accepted) MockResponse().setResponseCode(401) else command(Json.parseToJsonElement(body).jsonObject)
            else -> MockResponse().setResponseCode(404)
        }
    }

    private fun command(call: JsonObject): MockResponse {
        val name = call.getValue("command").jsonPrimitive.content
        val args = call.getValue("args").jsonObject
        calls += name to args
        return answers[name]?.invoke(args) ?: json("""{"message_id":"1","error_code":12,"details":"Invalid Command: $name"}""", 400)
    }
}

internal fun albumJson(id: Int, name: String = "Album $id") =
    """{"media_type":"album","item_id":"$id","provider":"library","name":"$name","sort_name":"${name.lowercase()}","uri":"library://album/$id","artists":[{"name":"Artist"}]}"""
