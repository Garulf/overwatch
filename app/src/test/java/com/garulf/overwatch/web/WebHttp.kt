package com.garulf.overwatch.web

import com.garulf.overwatch.web.pairing.PhonePairings
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.junit.Assert.assertEquals

class HttpReply(val code: Int, val bytes: ByteArray, val headers: okhttp3.Headers) {
    val body: String get() = bytes.decodeToString()
    val json: JsonObject get() = Json.parseToJsonElement(body).jsonObject
}

class WebHttp(private val port: Int) {
    private val client = OkHttpClient.Builder().readTimeout(5, TimeUnit.SECONDS).build()
    private val streamClient = client.newBuilder().readTimeout(0, TimeUnit.SECONDS).build()
    var cookie: String? = null

    fun url(path: String) = "http://127.0.0.1:$port$path"

    fun get(path: String): HttpReply = run(Request.Builder().url(url(path)).withCookie().build())

    fun post(path: String, body: String): HttpReply = run(
        Request.Builder().url(url(path))
            .header("X-Overwatch", "1")
            .withCookie()
            .post(body.toRequestBody("application/json".toMediaType()))
            .build(),
    )

    fun pair(pairings: PhonePairings): String {
        val offer = pairings.offer()
        val reply = post("/api/pair", """{"code":"${offer.code}"}""")
        assertEquals(reply.body, 200, reply.code)
        val token = reply.headers["Set-Cookie"]!!.substringAfter("ow_phone=").substringBefore(';')
        cookie = "ow_phone=$token"
        return token
    }

    fun events(path: String): EventReader {
        val call = streamClient.newCall(Request.Builder().url(url(path)).withCookie().build())
        return EventReader(call)
    }

    private fun Request.Builder.withCookie() = apply { cookie?.let { header("Cookie", it) } }

    private fun run(request: Request): HttpReply =
        client.newCall(request).execute().use { HttpReply(it.code, it.body.bytes(), it.headers) }
}

class EventReader(private val call: Call) : AutoCloseable {
    private val events = LinkedBlockingQueue<String>()
    private val ended = CountDownLatch(1)
    private val response: Response = call.execute()
    val code: Int = response.code
    val contentType: String? = response.header("Content-Type")

    init {
        Thread({ readAll() }, "test-events").apply { isDaemon = true }.start()
    }

    fun next(timeoutMs: Long = 5_000): JsonObject? =
        events.poll(timeoutMs, TimeUnit.MILLISECONDS)?.let { Json.parseToJsonElement(it).jsonObject }

    fun awaitEnd(timeoutMs: Long): Boolean = ended.await(timeoutMs, TimeUnit.MILLISECONDS)

    fun drainRaw(): List<String> = mutableListOf<String>().also { events.drainTo(it) }

    private fun readAll() {
        val source = response.body.source()
        val data = StringBuilder()
        try {
            while (true) {
                val line = source.readUtf8Line() ?: return
                when {
                    line.startsWith("data: ") -> data.append(line.removePrefix("data: "))
                    line.isEmpty() && data.isNotEmpty() -> {
                        events += data.toString()
                        data.clear()
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            ended.countDown()
        }
    }

    override fun close() {
        call.cancel()
        response.close()
    }
}
