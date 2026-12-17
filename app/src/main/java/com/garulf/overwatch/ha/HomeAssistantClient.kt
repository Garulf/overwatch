package com.garulf.overwatch.ha

import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeToSequence
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import okio.BufferedSource
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

private const val MAX_STATES_BYTES = 8L * 1024 * 1024
private const val URL_ERROR = "Enter a server address such as https://home.example.com or http://homeassistant.local:8123."
private const val LOCAL_ONLY = "Use HTTPS for Home Assistant outside your local network."

internal fun homeAssistantAddress(input: String): String {
    val text = input.trim()
    val url = text.toHttpUrlOrNull() ?: throw HaFailure(URL_ERROR)
    if (!text.startsWith("${url.scheme}://", ignoreCase = true) || text.any { it.isWhitespace() || it == '\\' } ||
        url.username.isNotEmpty() || url.password.isNotEmpty() || url.query != null || url.fragment != null
    ) throw HaFailure(URL_ERROR)
    return url.toString().trimEnd('/')
}

private object LocalDns : Dns {
    override fun lookup(hostname: String): List<InetAddress> =
        Dns.SYSTEM.lookup(hostname).filter {
            it.isSiteLocalAddress || it.isLinkLocalAddress || it.isLoopbackAddress ||
                (it.address.size == 16 && (it.address[0].toInt() and 0xfe) == 0xfc)
        }.ifEmpty { throw UnknownHostException(LOCAL_ONLY) }
}

private fun client() = OkHttpClient.Builder()
    .followRedirects(false)
    .followSslRedirects(false)
    .retryOnConnectionFailure(false)
    .callTimeout(12, TimeUnit.SECONDS)

private val secureClient by lazy { client().build() }
private val localClient by lazy {
    client().proxy(Proxy.NO_PROXY).dns(LocalDns).addInterceptor { chain ->
        // OkHttp can skip Dns.lookup for literal addresses.
        val host = chain.request().url.host
        if (':' in host || host.all { it.isDigit() || it == '.' }) LocalDns.lookup(host)
        chain.proceed(chain.request())
    }.build()
}

internal class HomeAssistantClient(address: String, token: String) : HaClient {
    override val address = homeAssistantAddress(address)
    private val base = (this.address + "/api/").toHttpUrl()
    private val token = token.trim().takeIf { it.isNotEmpty() && it.all { c -> c in '!'..'~' } }
        ?: throw HaFailure("Enter a valid long-lived access token.")
    private val http get() = if (base.isHttps) secureClient else localClient
    private val mutex = Mutex()
    private var registry: HaRegistry? = null
    private var loadedAt = TimeSource.Monotonic.markNow()

    private suspend fun registry(): HaRegistry = mutex.withLock {
        val current = registry
        if (current != null && loadedAt.elapsedNow() < 5.minutes) return current
        loadHaRegistry(http, base.resolve("websocket")!!, token).also {
            registry = it
            loadedAt = TimeSource.Monotonic.markNow()
        }
    }

    override suspend fun load(): List<HaEntity> = withContext(Dispatchers.IO) {
        val rooms = registry()
        request("states") { source ->
            if (source.request(MAX_STATES_BYTES + 1)) throw HaFailure("Home Assistant sent too much data.")
            readStates(source, rooms)
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun readStates(source: BufferedSource, rooms: HaRegistry): List<HaEntity> =
        try {
            Json.decodeToSequence<JsonObject>(source.inputStream(), DecodeSequenceMode.ARRAY_WRAPPED)
                .mapNotNull { it.asEntity(rooms) }
                .distinctBy { it.id }
                .toList()
        } catch (_: IllegalArgumentException) {
            throw HaFailure("Home Assistant sent an invalid device list.")
        }

    override suspend fun execute(entity: HaEntity, level: Int?) = withContext(Dispatchers.IO) {
        val (path, data) = entity.command(level)
        request(path, data) {}
    }

    private suspend fun <T> request(path: String, data: JsonObject? = null, read: (BufferedSource) -> T): T {
        val request = Request.Builder()
            .url(base.resolve(path)!!)
            .header("Authorization", "Bearer $token")
            .apply {
                if (data != null) post(ServiceCall(data))
            }
            .build()
        currentCoroutineContext().ensureActive()
        try {
            http.newCall(request).execute().use { response ->
                when (response.code) {
                    401 -> throw HaFailure("Home Assistant rejected the access token.")
                    403 -> throw HaFailure("Home Assistant denied access.")
                    !in 200..299 -> throw HaFailure("Home Assistant returned HTTP ${response.code}.")
                }
                return read(response.body.source())
            }
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            throw haConnectionFailure(e)
        }
    }
}

private class ServiceCall(data: JsonObject) : RequestBody() {
    private val bytes = data.toString().toByteArray()
    override fun isOneShot() = true
    override fun contentType() = "application/json".toMediaType()
    override fun contentLength() = bytes.size.toLong()
    override fun writeTo(sink: BufferedSink) {
        sink.write(bytes)
    }
}

internal fun haConnectionFailure(error: Throwable): HaFailure =
    if (error is UnknownHostException && error.message == LOCAL_ONLY) HaFailure(LOCAL_ONLY)
    else HaFailure("Could not reach Home Assistant. Check the server address and network.")
