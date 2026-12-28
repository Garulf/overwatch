package com.garulf.overwatch.cameras

import com.garulf.overwatch.http.await
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

private const val MAX_BYTES = 16L * 1024 * 1024
private const val CLIP_LIMIT = 20
private const val CLIP_MARGIN_SECONDS = 5
private const val BAD_ANSWER = "Frigate sent an answer this app can't read."
private const val LOGIN_ENDED = "Frigate ended the login. Reconnect in Settings if this stays."

internal interface CameraSource {
    suspend fun cameras(): List<Camera>
    suspend fun clips(cameras: List<Camera>): List<Clip>
    suspend fun deadCameras(): Set<String>
    suspend fun still(camera: String, height: Int): ByteArray?
}

internal class FrigateSession(
    val address: HttpUrl,
    http: OkHttpClient,
    private val tokens: FrigateTokens,
    overview: Map<String, String> = emptyMap(),
) : CameraSource {
    val overview = MutableStateFlow(overview)

    val media: OkHttpClient = http.newBuilder()
        .addInterceptor { chain ->
            val request = chain.request()
            if (!request.url.isFrigate()) chain.proceed(request)
            else chain.proceed(request.withToken(tokens.current()))
        }
        .authenticator { _, response ->
            val rejected = response.request.header("Authorization")?.removePrefix("Bearer ")
            if (rejected == null || response.priorResponse != null || !response.request.url.isFrigate()) null
            else tokens.renew(rejected)?.let { response.request.withToken(it) }
        }
        .build()
    private val api = media.newBuilder().callTimeout(12, TimeUnit.SECONDS).build()

    private fun HttpUrl.isFrigate() = host == address.host && port == address.port && isHttps == address.isHttps

    private fun Request.withToken(token: String) = newBuilder().header("Authorization", "Bearer $token").build()

    override suspend fun cameras(): List<Camera> {
        val allowed = get(url("api", "profile")) { response ->
            if (response.code == 404) null else response.json().strings("allowed_cameras")?.toSet()
        }
        return parseCameras(get(url("api", "config")) { it.json() } as? JsonObject ?: throw FrigateFailure(BAD_ANSWER), allowed)
    }

    override suspend fun clips(cameras: List<Camera>): List<Clip> {
        val ids = cameras.filter { it.clips }.map { it.id }.toSet()
        if (ids.isEmpty()) return emptyList()
        val url = url("api", "review").newBuilder()
            .addQueryParameter("limit", CLIP_LIMIT.toString())
            .addQueryParameter("cameras", ids.joinToString(","))
            .build()
        val answer = get(url) { it.json() } as? JsonArray ?: throw FrigateFailure(BAD_ANSWER)
        return parseClips(answer).filter { it.camera in ids }
    }

    override suspend fun deadCameras(): Set<String> =
        get(url("api", "stats")) { it.json() }.obj("cameras").orEmpty()
            .filterValues { it.value("camera_fps")?.doubleOrNull == 0.0 }.keys

    override suspend fun still(camera: String, height: Int): ByteArray? {
        val url = url("api", camera, "latest.jpg").newBuilder().addQueryParameter("height", height.toString()).build()
        return get(url) { response ->
            response.checked()
            if (response.header("X-Frigate-Offline").toBoolean()) null else response.bytes()
        }
    }

    fun thumbUrl(clip: Clip): String? =
        clip.thumb?.let { address.newBuilder().addPathSegments(it.removePrefix("/")).build().toString() }

    fun clipUrl(clip: Clip, nowSeconds: Long): String {
        val end = clip.end?.toLong()?.plus(CLIP_MARGIN_SECONDS)?.coerceAtMost(nowSeconds) ?: nowSeconds
        val start = clip.start.toLong() - CLIP_MARGIN_SECONDS
        return url("vod", clip.camera, "start", "$start", "end", "$end", "master.m3u8").toString()
    }

    fun liveRequest(stream: LiveStream): Request = Request.Builder()
        .url(url("live", "mse", "api", "ws").newBuilder().addQueryParameter("src", stream.name).build())
        .build()

    private fun url(vararg path: String): HttpUrl =
        address.newBuilder().apply { path.forEach(::addPathSegment) }.build()

    private suspend fun <T> get(url: HttpUrl, read: (Response) -> T): T = try {
        val response = api.newCall(Request.Builder().url(url).build()).await()
        withContext(Dispatchers.IO) { response.use(read) }
    } catch (e: IOException) {
        throw frigateFailure(e)
    }

    private fun Response.json(): JsonElement {
        checked()
        return try {
            Json.parseToJsonElement(bytes().decodeToString())
        } catch (_: SerializationException) {
            throw FrigateFailure(BAD_ANSWER)
        }
    }

    private fun Response.bytes(): ByteArray {
        val source = body.source()
        if (source.request(MAX_BYTES + 1)) throw FrigateFailure("Frigate sent too much data.")
        return source.readByteArray()
    }

    private fun Response.checked() {
        when (code) {
            in 200..299 -> Unit
            401 -> throw FrigateFailure(LOGIN_ENDED)
            403 -> throw FrigateFailure("Frigate denied access.")
            else -> throw FrigateFailure("Frigate returned HTTP $code.")
        }
    }
}
