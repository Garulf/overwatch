package com.garulf.overwatch.youtube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

const val YOUTUBE_FEED_BASE = "https://www.youtube.com/"

private const val NOT_FOUND = 404

fun youtubeHttpClient(): OkHttpClient =
    OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

interface YouTubeFeedApi {
    suspend fun uploads(channel: ChannelId): ChannelFeed
}

class YouTubeFeedClient(
    private val http: OkHttpClient,
    private val base: HttpUrl = YOUTUBE_FEED_BASE.toHttpUrl(),
    private val maxBytes: Long = 1_048_576,
) : YouTubeFeedApi {
    override suspend fun uploads(channel: ChannelId): ChannelFeed = withContext(Dispatchers.IO) {
        val xml = try {
            fetch("playlist_id", channel.uploadsPlaylistId())
        } catch (_: YouTubeFeedException.NotFound) {
            fetch("channel_id", channel.value)
        }
        parseFeed(xml, channel)
    }

    private fun fetch(param: String, value: String): String {
        val url = base.newBuilder().addPathSegments("feeds/videos.xml").addQueryParameter(param, value).build()
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (response.code == NOT_FOUND) throw YouTubeFeedException.NotFound()
            if (!response.isSuccessful) throw YouTubeFeedException.Http(response.code)
            val source = response.body.source()
            source.request(maxBytes + 1)
            if (source.buffer.size > maxBytes) throw YouTubeFeedException.TooLarge()
            return source.readUtf8()
        }
    }
}
