package com.garulf.overwatch.plex.live

import com.garulf.overwatch.plex.PlexHeaders
import com.garulf.overwatch.plex.PlexTokenInterceptor
import com.garulf.overwatch.plex.plexApiDefaults
import java.io.IOException
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal const val LIVE_UNREACHABLE = "Couldn't reach Plex's live channels."
internal const val LIVE_REFUSED = "Plex didn't accept this sign-in for its live channels."
internal const val LIVE_UNREADABLE = "Plex's live channels sent an answer Overwatch can't read."
internal const val LIVE_NOT_ALLOWED = "Live TV is turned off for this profile."
internal const val LIVE_NOT_LINKED = "Link a Plex user to this profile to watch live channels."

private const val AT_ONCE = 6
private val NOTHING_ON = JsonObject(mapOf("MediaContainer" to JsonObject(emptyMap())))

/** Plex's free streaming channels. The service is not documented, so anything missing or odd is skipped. */
internal class FreeChannels(
    private val token: suspend () -> String?,
    private val headers: suspend () -> PlexHeaders,
    private val base: HttpUrl = "https://epg.provider.plex.tv/".toHttpUrl(),
    http: OkHttpClient = OkHttpClient(),
) : LiveSource {
    private val api = http.newBuilder().plexApiDefaults().build()
    private val schedules = Semaphore(AT_ONCE)
    private val media = http.newBuilder().readTimeout(20, TimeUnit.SECONDS).build()

    override val origin = LiveOrigin.FREE

    override suspend fun categories(): List<LiveCategory> {
        val provider = fetch(url("")).obj("MediaProvider") ?: throw LiveFailure(LIVE_UNREADABLE)
        return provider.objects("Feature").filter { it.text("type") == "grid" }
            .flatMap { it.objects("GridChannelFilter") }
            .mapNotNull { filter ->
                val id = filter.text("identifier") ?: return@mapNotNull null
                LiveCategory(id, filter.text("title") ?: id)
            }.distinctBy { it.id }
    }

    override suspend fun channels(category: LiveCategory?): List<LiveChannel> {
        val query = if (category == null) emptyMap() else mapOf("genre" to category.id)
        return container(url("lineups/plex/channels", query)).objects("Channel").mapNotNull { it.toChannel() }.distinctBy { it.id }
    }

    override suspend fun programmes(channels: List<LiveChannel>, fromMs: Long, untilMs: Long): Map<String, List<Programme>> = coroutineScope {
        val dates = listOf(fromMs, untilMs - 1).map { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() }.distinct()
        val answers = channels.map { channel ->
            async {
                try {
                    Result.success(channel.id to airings(channel, dates).within(fromMs, untilMs))
                } catch (failure: LiveFailure) {
                    Result.failure(failure)
                }
            }
        }.awaitAll()
        if (answers.isNotEmpty() && answers.all { it.isFailure }) answers.first().getOrThrow()
        answers.mapNotNull { it.getOrNull() }.toMap()
    }

    /** Plex answers for one channel and one day in UTC at a time. */
    private suspend fun airings(channel: LiveChannel, dates: List<String>): List<Programme> = coroutineScope {
        dates.map { date ->
            async {
                val page = url("grid", mapOf("channelGridKey" to channel.key, "date" to date))
                schedules.withPermit { container(page, whenMissing = NOTHING_ON) }.objects("Metadata").flatMap { it.airings() }.map { it.second }
            }
        }.awaitAll().flatten()
    }

    override suspend fun tune(channel: LiveChannel): LiveStream {
        val target = base.resolve(channel.stream)?.takeIf { it.isHttps == base.isHttps } ?: throw LiveFailure(LIVE_UNREADABLE)
        val own = token() ?: throw LiveFailure(LIVE_NOT_LINKED)
        val about = headers()
        // A network interceptor sees every redirect, so the token stays with Plex when the video is somewhere else.
        val player = media.newBuilder()
            .addNetworkInterceptor(PlexTokenInterceptor({ base to own }, { about.identity() }))
            .build()
        return LiveStream(target.toString(), player)
    }

    private fun url(path: String, query: Map<String, String> = emptyMap()): HttpUrl =
        base.newBuilder().addPathSegments(path).apply { query.forEach { (name, value) -> addQueryParameter(name, value) } }.build()

    private suspend fun container(url: HttpUrl, whenMissing: JsonObject? = null): JsonObject =
        fetch(url, whenMissing).obj("MediaContainer") ?: throw LiveFailure(LIVE_UNREADABLE)

    private suspend fun fetch(url: HttpUrl, whenMissing: JsonObject? = null): JsonObject {
        val own = token() ?: throw LiveFailure(LIVE_NOT_LINKED)
        val request = headers().applyTo(Request.Builder().url(url), own).build()
        val (code, body) = try {
            api.newCall(request).answer()
        } catch (failure: IOException) {
            throw LiveFailure(LIVE_UNREACHABLE, failure)
        }
        if (code == 401 || code == 403) throw LiveFailure(LIVE_REFUSED)
        if (code == 404 && whenMissing != null) return whenMissing
        if (code !in 200..299) throw LiveFailure(LIVE_UNREACHABLE)
        return try {
            Json.parseToJsonElement(body) as? JsonObject
        } catch (_: SerializationException) {
            null
        } ?: throw LiveFailure(LIVE_UNREADABLE)
    }
}

private fun PlexHeaders.identity() = mapOf("X-Plex-Client-Identifier" to clientId, "X-Plex-Product" to "Overwatch")

internal suspend fun Call.answer(): Pair<Int, String> = suspendCancellableCoroutine { waiting ->
    waiting.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = waiting.resumeWithException(e)

        override fun onResponse(call: Call, response: Response) {
            val answer = runCatching { response.use { it.code to it.body.string() } }
            waiting.resumeWith(answer)
        }
    })
}

private fun JsonObject.toChannel(): LiveChannel? {
    val media = objects("Media")
    if (isProtected() || media.any { it.isProtected() }) return null
    val key = text("gridKey") ?: text("id") ?: return null
    val stream = media.flatMap { it.objects("Part") }.firstNotNullOfOrNull { it.text("key") } ?: text("key") ?: return null
    val title = text("title") ?: text("callSign") ?: return null
    return LiveChannel(LiveOrigin.FREE, key, stream, title, channelNumber(), text("thumb"))
}

/** Plex gives free channels without a number of their own "000". */
private fun JsonObject.channelNumber(): String? = text("vcn")?.takeIf { number -> number.any { it in '1'..'9' } }
