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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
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

private const val AT_ONCE = 4
private const val ONE_BY_ONE = 12
private const val MILLISECONDS_FROM = 100_000_000_000L
private val CHANNEL_LINKS = listOf("channelGridKey", "gridKey", "channelIdentifier", "channelID", "id", "key")

/** Plex's free streaming channels. The service is not documented, so anything missing or odd is skipped. */
internal class FreeChannels(
    private val token: suspend () -> String?,
    private val headers: suspend () -> PlexHeaders,
    private val base: HttpUrl = "https://epg.provider.plex.tv/".toHttpUrl(),
    http: OkHttpClient = OkHttpClient(),
) : LiveSource {
    private val api = http.newBuilder().plexApiDefaults().build()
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

    override suspend fun programmes(channels: List<LiveChannel>, fromMs: Long, untilMs: Long): Map<String, List<Programme>> {
        if (channels.size <= ONE_BY_ONE) return oneByOne(channels, fromMs, untilMs)
        val window = mapOf("beginningAt" to (fromMs / 1000).toString(), "endingAt" to (untilMs / 1000).toString())
        val ids = channels.associate { it.key to it.id }
        return container(url("grid", window)).objects("Metadata")
            .flatMap { item -> item.airings().mapNotNull { (media, programme) -> item.channelIn(ids, media)?.to(programme) } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, found) -> found.within(fromMs, untilMs) }
            .filterValues { it.isNotEmpty() }
    }

    private suspend fun oneByOne(channels: List<LiveChannel>, fromMs: Long, untilMs: Long) = coroutineScope {
        val limit = Semaphore(AT_ONCE)
        val dates = listOf(fromMs, untilMs - 1).map { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() }.distinct()
        channels.map { channel ->
            async {
                channel.id to dates.flatMap { date ->
                    val query = mapOf("channelGridKey" to channel.key, "date" to date)
                    limit.withPermit { container(url("grid", query)) }.objects("Metadata").flatMap { it.airings() }.map { it.second }
                }.within(fromMs, untilMs)
            }
        }.awaitAll().toMap().filterValues { it.isNotEmpty() }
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

    private suspend fun container(url: HttpUrl): JsonObject =
        fetch(url).obj("MediaContainer") ?: throw LiveFailure(LIVE_UNREADABLE)

    private suspend fun fetch(url: HttpUrl): JsonObject {
        val own = token() ?: throw LiveFailure(LIVE_NOT_LINKED)
        val request = headers().applyTo(Request.Builder().url(url), own).build()
        val (code, body) = try {
            api.newCall(request).answer()
        } catch (failure: IOException) {
            throw LiveFailure(LIVE_UNREACHABLE, failure)
        }
        if (code == 401 || code == 403) throw LiveFailure(LIVE_REFUSED)
        if (code !in 200..299) throw LiveFailure(LIVE_UNREACHABLE)
        return try {
            Json.parseToJsonElement(body) as? JsonObject
        } catch (_: SerializationException) {
            null
        } ?: throw LiveFailure(LIVE_UNREADABLE)
    }
}

private fun PlexHeaders.identity() = mapOf("X-Plex-Client-Identifier" to clientId, "X-Plex-Product" to "Overwatch")

private suspend fun Call.answer(): Pair<Int, String> = suspendCancellableCoroutine { waiting ->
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
    return LiveChannel(LiveOrigin.FREE, key, stream, title, text("vcn"), text("thumb"))
}

private fun JsonObject.isProtected() = text("drm").let { it == "true" || it == "1" }

/** Each time this programme is on, with the entry that says so. */
private fun JsonObject.airings(): List<Pair<JsonObject, Programme>> = objects("Media").mapNotNull { media ->
    val start = media.time("beginsAt") ?: return@mapNotNull null
    val end = media.time("endsAt") ?: return@mapNotNull null
    val title = text("title") ?: text("grandparentTitle") ?: return@mapNotNull null
    if (end <= start) return@mapNotNull null
    media to Programme(title, text("grandparentTitle"), text("summary"), start, end, text("art") ?: text("thumb") ?: text("grandparentArt"))
}

private fun JsonObject.channelIn(ids: Map<String, String>, media: JsonObject): String? =
    (listOf(media) + objects("Channel")).firstNotNullOfOrNull { place ->
        CHANNEL_LINKS.firstNotNullOfOrNull { name -> place.text(name)?.let(ids::get) }
    }

private fun List<Programme>.within(fromMs: Long, untilMs: Long): List<Programme> =
    filter { it.endMs > fromMs && it.startMs < untilMs }.distinctBy { it.startMs }.sortedBy { it.startMs }

private fun JsonObject.obj(name: String): JsonObject? = this[name] as? JsonObject

private fun JsonObject.objects(name: String): List<JsonObject> = (this[name] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()

private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

/** Plex gives seconds in some places and milliseconds in others. */
private fun JsonObject.time(name: String): Long? = text(name)?.toLongOrNull()?.let { if (it >= MILLISECONDS_FROM) it else it * 1000 }
