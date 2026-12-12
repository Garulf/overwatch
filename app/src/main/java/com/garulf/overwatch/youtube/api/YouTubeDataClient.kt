package com.garulf.overwatch.youtube.api

import com.garulf.overwatch.youtube.ChannelSeed
import com.garulf.overwatch.youtube.MAX_CHANNELS
import com.garulf.overwatch.youtube.parseChannelId
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

const val YOUTUBE_DATA_BASE = "https://www.googleapis.com/youtube/v3/"

private const val PAGE_SIZE = 50
private const val UNAUTHORIZED = 401
private const val MAX_BODY_BYTES = 1_048_576L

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
private data class ListPage(val items: List<Item> = emptyList(), val nextPageToken: String? = null)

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
            val page = get("subscriptions", accessToken) {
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
        get("channels", accessToken) {
            addQueryParameter("part", "snippet")
            addQueryParameter("mine", "true")
        }.items.firstOrNull()?.snippet?.title?.trim()?.ifEmpty { null }

    private fun Snippet.toSeed(): ChannelSeed? {
        val id = resourceId?.channelId?.let(::parseChannelId) ?: return null
        return ChannelSeed(id, title?.trim()?.ifEmpty { null })
    }

    private suspend fun get(path: String, accessToken: String, query: HttpUrl.Builder.() -> Unit): ListPage =
        decode(ListPage.serializer(), fetch(base.newBuilder().addPathSegments(path).apply(query).build(), accessToken))

    private suspend fun fetch(url: HttpUrl, accessToken: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("Authorization", "Bearer $accessToken").build()
        http().newCall(request).execute().use { response ->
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
