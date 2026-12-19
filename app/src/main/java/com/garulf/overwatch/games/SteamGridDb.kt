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

internal class GridKeyException(val missing: Boolean) :
    IOException(if (missing) "SteamGridDB key missing" else "SteamGridDB key rejected")

internal data class GridPage(val urls: List<String>, val hasMore: Boolean)

@Serializable
private data class GridResponse<T>(
    val success: Boolean,
    val data: List<T>,
    val total: Int? = null,
    val limit: Int = 50,
)

@Serializable
internal data class GridGame(val id: Int, val name: String)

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
            GridKind.COVER -> width == 600 && height == 900
            GridKind.HEADER -> (width == 920 && height == 430) || (width == 460 && height == 215)
            GridKind.HERO -> width >= 1280 && height >= 400 && width > height
            GridKind.LOGO -> width > 0 && height > 0
        }
    }
}

internal fun trustedImage(value: String): Boolean {
    val url = value.toHttpUrlOrNull() ?: return false
    return url.isHttps && url.port == 443 && url.host.endsWith(".steamgriddb.com") &&
        url.username.isEmpty() && url.password.isEmpty() && url.query == null && url.fragment == null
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

    suspend fun search(title: String): List<GridGame> = withContext(Dispatchers.IO) {
        val query = title.trim()
        if (query.isEmpty() || query == "." || query == "..") return@withContext emptyList()
        games(query, requireKey()).distinctBy { it.id }
    }

    suspend fun choices(game: GridGame, kind: GridKind, page: Int = 0): GridPage = withContext(Dispatchers.IO) {
        require(game.id > 0 && page >= 0)
        images("game/${game.id}", kind, requireKey(), page)
    }

    private suspend fun requireKey() = key.first() ?: throw GridKeyException(missing = true)

    // Read through expired matches without waiting on the network lookup lock.
    suspend fun cachedAppBanner(label: String): String? = withContext(Dispatchers.IO) {
        val title = normalizeTitle(label)
        if (title.isEmpty() || isGenericTitle(title) || key.first() == null) return@withContext null
        val id = cacheFile("search/$title").readCached()?.toIntOrNull() ?: return@withContext null
        cacheFile("${GridKind.HEADER.path}/game/$id").readCached()?.takeIf(::trustedImage)
    }

    suspend fun url(art: SteamGridArt): String? = withContext(Dispatchers.IO) {
        val title = normalizeTitle(art.title)
        if (title.isEmpty() || isGenericTitle(title)) return@withContext null
        lock.withLock {
            val token = key.first() ?: return@withLock null
            val game = art.steamId?.let { "steam/$it" } ?: run {
                val id = cached("search/$title") {
                    games(art.title, token).filter { normalizeTitle(it.name) == title }
                        .map { it.id }.distinct().singleOrNull()?.toString()
                }?.toIntOrNull() ?: return@withLock null
                "game/$id"
            }
            val kind = art.kind
            val path = if (kind == GridKind.COVER) "covers/$game" else "${kind.path}/$game"
            cached(path) { images(game, kind, token).urls.firstOrNull() }?.takeIf(::trustedImage)
        }
    }

    private fun games(title: String, token: GridKey): List<GridGame> {
        val url = base.newBuilder().addPathSegments("search/autocomplete").addPathSegment(title).build()
        return get<GridGame>(url, token).data.filter { it.id > 0 && it.name.isNotBlank() }
    }

    private fun images(game: String, kind: GridKind, token: GridKey, page: Int = 0): GridPage {
        val query = base.newBuilder().addPathSegments("${kind.path}/$game")
            .addQueryParameter("types", "static")
            .addQueryParameter("nsfw", "false")
            .addQueryParameter("humor", "false")
            .addQueryParameter("epilepsy", "false")
        if (page > 0) query.addQueryParameter("page", page.toString())
        if (kind == GridKind.COVER) query.addQueryParameter("dimensions", "600x900")
        if (kind == GridKind.HEADER) query.addQueryParameter("dimensions", "920x430,460x215")
        val response = get<GridImage>(query.build(), token)
        val matches = response.data.filter { it.suitable(kind) }
        val ordered = if (kind == GridKind.HEADER) matches.sortedByDescending { it.width } else matches
        val more = response.total?.let { (page + 1L) * response.limit < it } ?: (response.data.size >= response.limit)
        return GridPage(ordered.map { it.url }.distinct(), more)
    }

    private inline fun <reified T> get(url: HttpUrl, token: GridKey): GridResponse<T> {
        val request = Request.Builder().url(url).header("Authorization", "Bearer ${token.value}").build()
        http.newCall(request).execute().use { response ->
            if (response.code == 401 || response.code == 403) {
                rejected.value = true
                throw GridKeyException(missing = false)
            }
            if (!response.isSuccessful) throw IOException("SteamGridDB HTTP ${response.code}")
            val body = try {
                json.decodeFromString<GridResponse<T>>(response.body.string())
            } catch (_: SerializationException) {
                throw IOException("Invalid SteamGridDB response")
            }
            if (!body.success) throw IOException("SteamGridDB request failed")
            rejected.value = false
            return body
        }
    }

    // Coil caches the image bytes. Retain only the selected ID or public URL here.
    private fun cacheFile(name: String) = File(cache, name.encodeUtf8().sha256().hex())

    private fun File.readCached() = try { takeIf { it.isFile }?.readText() } catch (_: IOException) { null }

    private fun cached(name: String, lookup: () -> String?): String? {
        val file = cacheFile(name)
        val previous = file.readCached()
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
