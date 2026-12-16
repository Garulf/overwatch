package com.garulf.overwatch.youtube.api

import com.garulf.overwatch.youtube.ChannelSeed
import com.garulf.overwatch.youtube.MAX_CHANNELS
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.parseChannelId
import java.io.IOException
import java.time.Duration
import java.time.format.DateTimeParseException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

const val YOUTUBE_DATA_BASE = "https://www.googleapis.com/youtube/v3/"

private const val PAGE_SIZE = 50
private const val SEARCH_LIMIT = 5
private const val UNAUTHORIZED = 401
private const val MAX_BODY_BYTES = 1_048_576L
private val videoIdPattern = Regex("[A-Za-z0-9_-]{11}")

class YouTubeUnauthorizedException : IOException("YouTube rejected the access token")

interface YouTubeDataApi {
    suspend fun subscriptions(accessToken: String, limit: Int = MAX_CHANNELS): List<ChannelSeed>
    suspend fun myChannelTitle(accessToken: String): String?
}

@Serializable
private data class ResourceId(val channelId: String? = null)

@Serializable
private data class Snippet(val title: String? = null, val resourceId: ResourceId? = null)

@Serializable
private data class Item(val snippet: Snippet? = null)

@Serializable
private data class ListPage<T>(val items: List<T> = emptyList(), val nextPageToken: String? = null)

class YouTubeDataClient(
    private val http: () -> OkHttpClient,
    private val base: HttpUrl = YOUTUBE_DATA_BASE.toHttpUrl(),
) : YouTubeDataApi {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun subscriptions(accessToken: String, limit: Int): List<ChannelSeed> {
        val seeds = LinkedHashMap<String, ChannelSeed>()
        val seenTokens = HashSet<String>()
        var pageToken: String? = null
        do {
            val page = get("subscriptions", accessToken, Item.serializer()) {
                addQueryParameter("part", "snippet")
                addQueryParameter("mine", "true")
                addQueryParameter("maxResults", PAGE_SIZE.toString())
                addQueryParameter("order", "relevance")
                pageToken?.let { addQueryParameter("pageToken", it) }
            }
            for (item in page.items) {
                if (seeds.size >= limit) break
                val seed = item.snippet?.toSeed() ?: continue
                seeds.putIfAbsent(seed.id.value, seed)
            }
            pageToken = page.nextPageToken
            if (pageToken != null && !seenTokens.add(pageToken)) throw IOException("YouTube repeated a page")
        } while (pageToken != null && seeds.size < limit)
        return seeds.values.toList()
    }

    override suspend fun myChannelTitle(accessToken: String): String? =
        get("channels", accessToken, Item.serializer()) {
            addQueryParameter("part", "snippet")
            addQueryParameter("mine", "true")
        }.items.firstOrNull()?.snippet?.title?.trim()?.ifEmpty { null }

    internal suspend fun lookupVideos(accessToken: String, title: String, channel: String): List<YouTubeVideo> {
        if (title.isBlank() || channel.isBlank()) return emptyList()
        val search = get("search", accessToken, JsonElement.serializer()) {
            addQueryParameter("part", "snippet")
            addQueryParameter("type", "video")
            addQueryParameter("q", "${title.trim()} ${channel.trim()}")
            addQueryParameter("maxResults", SEARCH_LIMIT.toString())
            addQueryParameter("fields", "items(id/videoId)")
        }
        val ids = search.items.asSequence().filterIsInstance<JsonObject>().mapNotNull { item ->
            val id = item["id"] as? JsonObject
            id?.text("videoId")?.takeIf(videoIdPattern::matches)
        }.distinct().take(SEARCH_LIMIT).toSet()
        if (ids.isEmpty()) return emptyList()

        val details = get("videos", accessToken, JsonElement.serializer()) {
            addQueryParameter("part", "snippet,contentDetails")
            addQueryParameter("id", ids.joinToString(","))
            addQueryParameter("fields", "items(id,snippet(title,channelId,channelTitle),contentDetails(duration))")
        }
        return details.items.filterIsInstance<JsonObject>().mapNotNull { it.toVideo(ids) }.distinctBy { it.videoId }
    }

    private fun Snippet.toSeed(): ChannelSeed? {
        val id = resourceId?.channelId?.let(::parseChannelId) ?: return null
        return ChannelSeed(id, title?.trim()?.ifEmpty { null })
    }

    private suspend fun <T> get(
        path: String,
        accessToken: String,
        item: KSerializer<T>,
        query: HttpUrl.Builder.() -> Unit,
    ): ListPage<T> {
        val url = base.newBuilder().addPathSegments(path).apply(query).build()
        return decode(ListPage.serializer(item), fetch(url, accessToken))
    }

    private suspend fun fetch(url: HttpUrl, accessToken: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("Authorization", "Bearer $accessToken").build()
        val call = http().newCall(request)
        currentCoroutineContext().ensureActive()
        call.execute().use { response ->
            if (response.code == UNAUTHORIZED) throw YouTubeUnauthorizedException()
            if (!response.isSuccessful) throw IOException("YouTube Data API failed (HTTP ${response.code})")
            val source = response.body.source()
            source.request(MAX_BODY_BYTES + 1)
            if (source.buffer.size > MAX_BODY_BYTES) throw IOException("YouTube sent too much")
            source.readUtf8()
        }
    }

    private fun <T> decode(serializer: KSerializer<T>, body: String): T =
        try {
            json.decodeFromString(serializer, body)
        } catch (e: IllegalArgumentException) {
            throw IOException("YouTube sent an unreadable response")
        }
}

private fun JsonObject.text(key: String): String? =
    (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonObject.toVideo(requested: Set<String>): YouTubeVideo? {
    val id = text("id")?.takeIf { it in requested } ?: return null
    val snippet = get("snippet") as? JsonObject ?: return null
    val rawChannelId = snippet.text("channelId") ?: return null
    val channelId = parseChannelId(rawChannelId)?.takeIf { it.value == rawChannelId } ?: return null
    val channel = snippet.text("channelTitle")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val title = snippet.text("title")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val details = get("contentDetails") as? JsonObject ?: return null
    val duration = details.text("duration") ?: return null
    if ('-' in duration || '+' in duration) return null
    val millis = try {
        Duration.parse(duration).toMillis()
    } catch (_: DateTimeParseException) {
        return null
    } catch (_: ArithmeticException) {
        return null
    }
    if (millis <= 0) return null
    return YouTubeVideo(id, channelId, channel, title, publishedAt = 0L, durationMs = millis)
}
