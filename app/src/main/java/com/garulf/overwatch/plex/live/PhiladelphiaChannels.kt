package com.garulf.overwatch.plex.live

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

private const val ACTION_NEWS = "wpvi-news"
private const val NEWS_UNAVAILABLE = "Couldn't open the 6abc Action News stream."

private val stations = listOf(
    LiveChannel(
        LiveOrigin.LOCAL, "kyw-news",
        "https://phila5bcfb03.airspace-cdn.cbsivideo.com/live/manifest.m3u8",
        "CBS News Philadelphia",
        logo = "https://assets1.cbsnewsstatic.com/hub/i/r/2023/11/06/a7afdc73-333a-4faf-a06f-e0004e9621d5/" +
            "thumbnail/1200x630/3d76fa034e255f96498281a4f242387a/keyart-philadelphia-1920x1080.jpg",
    ),
    LiveChannel(
        LiveOrigin.LOCAL, ACTION_NEWS, "sNi1KbGCJ3o", "6abc Action News",
        logo = "https://cdn.abcotvs.com/dip/images/14517651_031224-wpvi-action-news-2024-generic-img.png",
    ),
    LiveChannel(
        LiveOrigin.LOCAL, "wpvi-weather",
        "https://d1i339xboizr30.cloudfront.net/out/v1/ada84b03daf348f4896a39ac2a9f829d/" +
            "ADHOC-WPVI-02-cmaf-manifest/ADHOC-WPVI-02-index.m3u8",
        "6abc StormTracker 6",
        logo = "https://cdn.abcotvs.com/dip/images/14517668_031224-wpvi-storm-tracker-6-2024-generic-img.png",
    ),
    LiveChannel(
        LiveOrigin.LOCAL, "wcau-news",
        "https://d2kowtvrzzi7ps.cloudfront.net/11602/88889705/hls/master.m3u8?ads.xumo_channelId=88889705a&ads.xumo_streamId=88889705",
        "NBC10 Philadelphia News",
        logo = "https://media.nbcphiladelphia.com/2019/09/cropped-NBC_Philadelphia.png",
    ),
    LiveChannel(
        LiveOrigin.LOCAL, "wtxf-news",
        "https://amg00488-foxdigital-fox29philadelphiawtx-vizious-x0v1b.amagi.tv/playlist/" +
            "amg00488-foxdigital-fox29philadelphiawtx-vizious/playlist.m3u8",
        "FOX 29 Philadelphia News",
        logo = "https://static.foxtv.com/static/orion/img/wtxf/favicons/apple-touch-icon-180x180.png",
    ),
)

internal class PhiladelphiaChannels(
    private val youtubePlayer: HttpUrl = "https://www.youtube.com/youtubei/v1/player".toHttpUrl(),
) : LiveSource {
    override val origin = LiveOrigin.LOCAL
    private val category = LiveCategory("philadelphia", "Philadelphia", origin)
    private val http = OkHttpClient.Builder().readTimeout(20, TimeUnit.SECONDS).build()

    override suspend fun categories() = listOf(category)

    override suspend fun channels(category: LiveCategory?) =
        if (category == null || category == this.category) stations else emptyList()

    override suspend fun programmes(channels: List<LiveChannel>, fromMs: Long, untilMs: Long) =
        channels.associate { it.id to emptyList<Programme>() }

    override suspend fun tune(channel: LiveChannel): LiveStream {
        val station = stations.firstOrNull { it.id == channel.id } ?: throw LiveFailure("Unknown Philadelphia channel.")
        val url = if (station.key == ACTION_NEWS) actionNews(station.stream) else station.stream
        return LiveStream(url, http)
    }

    // YouTube's live manifest expires, so only the video ID belongs in the cached lineup.
    private suspend fun actionNews(videoId: String): String {
        val body = """{"videoId":"$videoId","context":{"client":{"clientName":"ANDROID","clientVersion":"21.08.266"}}}"""
        val request = Request.Builder().url(youtubePlayer).post(body.toRequestBody("application/json".toMediaType())).build()
        val (code, response) = try {
            http.newCall(request).answer()
        } catch (failure: IOException) {
            throw LiveFailure(NEWS_UNAVAILABLE, failure)
        }
        if (code !in 200..299) throw LiveFailure(NEWS_UNAVAILABLE)
        val player = try {
            Json.parseToJsonElement(response) as? JsonObject
        } catch (failure: SerializationException) {
            throw LiveFailure(NEWS_UNAVAILABLE, failure)
        }
        val url = player?.obj("streamingData")?.text("hlsManifestUrl")?.toHttpUrlOrNull()
        if (url == null || !url.isHttps || !url.host.endsWith(".googlevideo.com")) throw LiveFailure(NEWS_UNAVAILABLE)
        return url.toString()
    }
}
