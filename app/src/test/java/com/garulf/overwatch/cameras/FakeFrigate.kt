package com.garulf.overwatch.cameras

import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest

internal const val TEST_USER = "tv"
internal const val TEST_PHRASE = "drawn-picture"

internal class FakeFrigate {
    val server = MockWebServer()
    val logins = AtomicInteger()
    val seen = CopyOnWriteArrayList<String>()
    val answers = mutableMapOf(
        "/api/profile" to """{"username":"tv","role":"viewer","allowed_cameras":["porch","shed"]}""",
        "/api/config" to """{"cameras":{"porch":{},"shed":{"ui":{"review":false}},"attic":{}}}""",
        "/api/review" to "[]",
        "/api/stats" to """{"cameras":{"porch":{"camera_fps":5.1},"shed":{"camera_fps":0.0}}}""",
    )
    @Volatile var role = "viewer"
    @Volatile var lifetimeSeconds = 86_400L
    @Volatile var loginCode = 200
    @Volatile var accepted: String? = null
    @Volatile var rejectAll = false
    var other: (RecordedRequest) -> MockResponse = { MockResponse().setResponseCode(404) }

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = answer(request)
        }
    }

    private fun answer(request: RecordedRequest): MockResponse {
        val path = request.requestUrl!!.encodedPath
        seen += request.path!!
        if (path == "/api/login") return login(request)
        if (rejectAll || request.getHeader("Authorization") != "Bearer $accepted") return MockResponse().setResponseCode(401)
        return answers[path]?.let { MockResponse().setBody(it) } ?: other(request)
    }

    private fun login(request: RecordedRequest): MockResponse {
        val number = logins.incrementAndGet()
        val body = request.body.readUtf8()
        if (loginCode != 200) return MockResponse().setResponseCode(loginCode)
        if (TEST_USER !in body || TEST_PHRASE !in body) return MockResponse().setResponseCode(401)
        val issued = 1_000_000L + number
        val claims = """{"sub":"tv","role":"$role","iat":$issued,"exp":${issued + lifetimeSeconds}}"""
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val token = listOf("{}", claims, "sign").joinToString(".") { encoder.encodeToString(it.toByteArray()) }
        accepted = token
        return MockResponse()
            .addHeader("Set-Cookie", "theme=dark; Path=/")
            .addHeader("Set-Cookie", "renamed_cookie=$token; HttpOnly; Path=/")
    }

    fun requests(path: String) = seen.count { it.substringBefore('?') == path }
}
