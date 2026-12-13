package com.garulf.overwatch.games

import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.ByteString.Companion.encodeUtf8

internal data class GridKey(val value: String) {
    override fun toString() = "GridKey(***)"
}

@Serializable
private data class GridResponse<T>(val success: Boolean, val data: List<T>)

@Serializable
private data class GridGame(val id: Int, val name: String)

@Serializable
private data class GridImage(
    val url: String,
    val width: Int = 0,
    val height: Int = 0,
    val nsfw: JsonPrimitive? = null,
    val humor: JsonPrimitive? = null,
    val epilepsy: JsonPrimitive? = null,
    val mime: String? = null,
    val tags: List<String> = emptyList(),
) {
    fun suitable(kind: GridKind): Boolean {
        if (listOf(nsfw, humor, epilepsy).any { it != null && it.content !in listOf("false", "0") }) return false
        if (tags.any { it.lowercase() in listOf("nsfw", "humor", "epilepsy", "animated") }) return false
        if (mime != null && mime !in listOf("image/png", "image/jpeg", "image/webp")) return false
        if (!trustedImage(url)) return false
        return when (kind) {
            GridKind.HEADER -> (width == 920 && height == 430) || (width == 460 && height == 215)
            GridKind.HERO -> width >= 1280 && height >= 400 && width > height
            GridKind.LOGO -> width > 0 && height > 0
        }
    }
}

private fun trustedImage(value: String): Boolean {
    val url = value.toHttpUrlOrNull() ?: return false
    return url.isHttps && url.port == 443 && url.host.endsWith(".steamgriddb.com") &&
        url.username.isEmpty() && url.password.isEmpty() && url.query == null
}

internal class SteamGridDb(
    private val key: Flow<GridKey?>,
    private val cache: File,
    client: OkHttpClient,
    private val base: HttpUrl = "https://www.steamgriddb.com/api/v2/".toHttpUrl(),
) {
    private val http = client.newBuilder().followRedirects(false).callTimeout(8, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    val rejected = MutableStateFlow(false)

    suspend fun url(art: SteamGridArt): String? = withContext(Dispatchers.IO) {
        val title = normalizeTitle(art.title)
        if (title.isEmpty() || isGenericTitle(title)) return@withContext null
        lock.withLock {
            val token = key.first() ?: return@withLock null
            val game = art.steamId?.let { "steam/$it" } ?: run {
                val id = cached("search/$title") {
                    val search = base.newBuilder().addPathSegments("search/autocomplete").addPathSegment(art.title).build()
                    get<GridGame>(search, token).filter { it.id > 0 && normalizeTitle(it.name) == title }
                        .map { it.id }.distinct().singleOrNull()?.toString()
                }?.toIntOrNull() ?: return@withLock null
                "game/$id"
            }
            val kind = art.kind
            val path = "${kind.path}/$game"
            cached(path) {
                val query = base.newBuilder().addPathSegments(path)
                    .addQueryParameter("types", "static")
                    .addQueryParameter("nsfw", "false")
                    .addQueryParameter("humor", "false")
                    .addQueryParameter("epilepsy", "false")
                if (kind == GridKind.HEADER) query.addQueryParameter("dimensions", "920x430,460x215")
                val matches = get<GridImage>(query.build(), token).filter { it.suitable(kind) }
                val best = if (kind == GridKind.HEADER) matches.maxByOrNull { it.width } else matches.firstOrNull()
                best?.url
            }?.takeIf(::trustedImage)
        }
    }

    private inline fun <reified T> get(url: HttpUrl, token: GridKey): List<T> {
        val request = Request.Builder().url(url).header("Authorization", "Bearer ${token.value}").build()
        http.newCall(request).execute().use { response ->
            if (response.code == 401 || response.code == 403) rejected.value = true
            if (!response.isSuccessful) throw IOException("SteamGridDB HTTP ${response.code}")
            val body = try {
                json.decodeFromString<GridResponse<T>>(response.body.string())
            } catch (_: SerializationException) {
                throw IOException("Invalid SteamGridDB response")
            }
            if (!body.success) throw IOException("SteamGridDB request failed")
            rejected.value = false
            return body.data
        }
    }

    // Coil caches the image bytes. Retain only the selected ID or public URL here.
    private fun cached(name: String, lookup: () -> String?): String? {
        val file = File(cache, name.encodeUtf8().sha256().hex())
        val previous = try { file.takeIf { it.isFile }?.readText() } catch (_: IOException) { null }
        val lifetime = if (previous.isNullOrEmpty()) TimeUnit.HOURS.toMillis(6) else TimeUnit.DAYS.toMillis(7)
        if (previous != null && System.currentTimeMillis() - file.lastModified() in 0 until lifetime) {
            return previous.ifEmpty { null }
        }
        val value = try { lookup() } catch (e: IOException) {
            return previous?.ifEmpty { null } ?: throw e
        }
        try {
            cache.mkdirs()
            file.writeText(value.orEmpty())
        } catch (_: IOException) {
            // A full cache should still allow the current image to display.
        }
        return value
    }
}
