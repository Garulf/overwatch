package com.garulf.overwatch.plex

import android.util.Log
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.EMPTY

interface PlexServerApi {
    suspend fun sections(): List<PlexSection>
    suspend fun browse(
        path: String,
        query: Map<String, String>,
        pageStart: Int? = null,
        pageSize: Int = 100,
    ): String? = null
    suspend fun sectionItems(section: PlexSection): List<PlexItem>
    suspend fun recentlyAdded(section: PlexSection): List<PlexItem>
    suspend fun recentlyPlayed(section: PlexSection): List<PlexItem>
    suspend fun unwatchedMovies(section: PlexSection): List<PlexItem>
    suspend fun children(ratingKey: String): List<PlexItem>
    suspend fun detail(ratingKey: String, includeOnDeck: Boolean = false): PlexDetail?
    suspend fun playback(ratingKey: String): PlexPlayback? = null
    suspend fun continueWatching(): List<PlexItem>
    suspend fun sessions(): List<PlexSession>
    suspend fun setWatched(ratingKey: String, watched: Boolean)
    suspend fun selectStreams(partId: Long, audioStreamId: Long?, subtitleStreamId: Long?)
    suspend fun relatedHubs(ratingKey: String, count: Int = RELATED_COUNT): List<PlexHub>
    suspend fun hubItems(key: String): List<PlexItem>
    suspend fun sectionFiltered(sectionKey: String, filter: String, kind: PlexKind): List<PlexItem>
    suspend fun liveTv(): PlexLiveLookup = PlexLiveLookup(null)
}

internal const val RECENT_EPISODES_PAGE_SIZE = 100
internal const val RECENT_MOVIES_PAGE_SIZE = 40
internal const val RECENTLY_PLAYED_LIMIT = 100
internal const val UNWATCHED_PAGE_SIZE = 60
internal const val FILTERED_PAGE_SIZE = 24
private const val TUNE_TIMEOUT_S = 30L
private const val LIBRARY_IDENTIFIER = "com.plexapp.plugins.library"

class PlexServerClient(
    private val http: OkHttpClient,
    baseUri: String,
    private val token: String,
    private val headers: suspend () -> PlexHeaders,
    private val pageSize: Int = 200,
) : PlexServerApi {
    private val base: HttpUrl = baseUri.toHttpUrl()

    override suspend fun sections(): List<PlexSection> =
        parsing { parseSections(fetch("library/sections")) }

    override suspend fun browse(
        path: String,
        query: Map<String, String>,
        pageStart: Int?,
        pageSize: Int,
    ): String? = execute(request(path, query, pageStart, pageSize), allowNotFound = true)

    override suspend fun sectionItems(section: PlexSection): List<PlexItem> {
        val collected = mutableListOf<PlexItem>()
        var total = Int.MAX_VALUE
        while (collected.size < total) {
            val body = fetch(
                "library/sections/${section.key}/all",
                query = mapOf("type" to section.kind.typeNumber.toString()),
                pageStart = collected.size,
            )
            val container = parsing { parseContainer(body) }
            val page = container.items()
            if (page.isEmpty()) break
            collected += page.map { it.copy(sectionKey = it.sectionKey ?: section.key) }
            total = container.totalSize ?: collected.size
        }
        return collected
    }

    override suspend fun recentlyAdded(section: PlexSection): List<PlexItem> {
        val type = if (section.kind == PlexKind.SHOW) PlexKind.EPISODE else section.kind
        val size = if (type == PlexKind.EPISODE) RECENT_EPISODES_PAGE_SIZE else RECENT_MOVIES_PAGE_SIZE
        return sectionPage(section, size, mapOf("type" to type.typeNumber.toString()))
    }

    override suspend fun recentlyPlayed(section: PlexSection): List<PlexItem> {
        val type = if (section.kind == PlexKind.SHOW) PlexKind.EPISODE else section.kind
        return sectionPage(
            section,
            RECENTLY_PLAYED_LIMIT,
            mapOf("type" to type.typeNumber.toString()),
            sort = "lastViewedAt:desc",
        ).filter { it.kind == type && (it.lastViewedAt ?: 0L) > 0 }
    }

    override suspend fun unwatchedMovies(section: PlexSection): List<PlexItem> =
        sectionPage(
            section,
            UNWATCHED_PAGE_SIZE,
            mapOf("type" to PlexKind.MOVIE.typeNumber.toString(), "unwatched" to "1"),
        )

    private suspend fun sectionPage(
        section: PlexSection,
        size: Int,
        query: Map<String, String>,
        sort: String = "addedAt:desc",
    ): List<PlexItem> {
        val body = fetch(
            "library/sections/${section.key}/all",
            query = query + ("sort" to sort),
            pageStart = 0,
            pageSize = size,
        )
        return parsing { parseContainer(body) }.items().map { it.copy(sectionKey = it.sectionKey ?: section.key) }
    }

    override suspend fun children(ratingKey: String): List<PlexItem> {
        val body = fetch("library/metadata/$ratingKey/children", mapOf("excludeAllLeaves" to "1"))
        return parsing { parseChildren(body) }
    }

    override suspend fun detail(ratingKey: String, includeOnDeck: Boolean): PlexDetail? {
        val query = if (includeOnDeck) mapOf("includeOnDeck" to "1") else emptyMap()
        val response = fetchOrNull("library/metadata/$ratingKey", query) ?: return null
        return parsing { parsePlexDetail(response) }
    }

    override suspend fun playback(ratingKey: String): PlexPlayback? {
        if (ratingKey.toLongOrNull() == null) return null
        val query = mapOf("includeMarkers" to "1", "includeChapters" to "1")
        val body = fetchOrNull("library/metadata/$ratingKey", query) ?: return null
        val dto = parsing { parseContainer(body) }.metadata.firstOrNull { it.ratingKey == ratingKey } ?: return null
        val sessionId = UUID.randomUUID().toString()
        return dto.toPlayback(this, base, http.playbackClient(base, headers(), token, sessionId), sessionId)
    }

    internal suspend fun timeline(sessionId: String, query: Map<String, String>) {
        val builder = request(":/timeline", query).header(SESSION_HEADER, sessionId).post(EMPTY)
        execute(builder, allowNotFound = false)
    }

    internal suspend fun stopTranscode(sessionId: String, transcodeId: String) {
        val builder = request("video/:/transcode/universal/stop", mapOf("session" to transcodeId))
        execute(builder.header(SESSION_HEADER, sessionId), allowNotFound = true)
    }

    override suspend fun continueWatching(): List<PlexItem> {
        val body = fetchOrNull("hubs/continueWatching/items") ?: fetch("library/onDeck")
        return parsing { parsePlexItems(body) }
    }

    override suspend fun sessions(): List<PlexSession> =
        parsing { parseSessions(fetch("status/sessions")) }

    override suspend fun setWatched(ratingKey: String, watched: Boolean) {
        val path = if (watched) ":/scrobble" else ":/unscrobble"
        fetch(path, mapOf("key" to ratingKey, "identifier" to LIBRARY_IDENTIFIER))
    }

    override suspend fun selectStreams(partId: Long, audioStreamId: Long?, subtitleStreamId: Long?) {
        val query = buildMap {
            put("allParts", "1")
            audioStreamId?.let { put("audioStreamID", it.toString()) }
            subtitleStreamId?.let { put("subtitleStreamID", it.toString()) }
        }
        execute(request("library/parts/$partId", query).put(EMPTY), allowNotFound = false)
    }

    override suspend fun relatedHubs(ratingKey: String, count: Int): List<PlexHub> {
        val query = mapOf("count" to count.toString())
        val body = fetchOrNull("hubs/metadata/$ratingKey/related", query)
            ?: fetchOrNull("library/metadata/$ratingKey/related", query)
            ?: return emptyList()
        return parsing { parseHubs(body) }
    }

    override suspend fun hubItems(key: String): List<PlexItem> {
        val url = sameServerUrl(key) ?: return emptyList()
        val body = execute(headers().applyTo(Request.Builder().url(url), token), allowNotFound = true) ?: return emptyList()
        return parsing { parsePlexItems(body) }
    }

    override suspend fun sectionFiltered(sectionKey: String, filter: String, kind: PlexKind): List<PlexItem> {
        val name = filter.substringBefore('=')
        val value = filter.substringAfter('=', missingDelimiterValue = "")
        if (name.isBlank() || value.isBlank()) return emptyList()
        val body = fetch(
            "library/sections/$sectionKey/all",
            query = mapOf("type" to kind.typeNumber.toString(), name to value),
            pageStart = 0,
            pageSize = FILTERED_PAGE_SIZE,
        )
        return parsing { parsePlexItems(body) }
    }

    /** Looks where people without admin rights may look too. The recorder list itself is for admins only. */
    override suspend fun liveTv(): PlexLiveLookup {
        val body = try {
            fetchOrNull("media/providers")
        } catch (refusal: PlexRefusedException) {
            if (refusal.code == 403) return PlexLiveLookup(null, refused = true)
            throw refusal
        }
        val guide = body?.let { parsing { liveGuideName(it) } }
        return PlexLiveLookup(guide?.let { PlexLiveTv(this, it) })
    }

    internal suspend fun live(path: String, query: Map<String, String> = emptyMap()): String = fetch(path, query)

    internal suspend fun tune(recorder: String, channel: String, sessionId: String): String {
        require('/' !in channel) { "Unexpected channel" }
        val builder = request("livetv/dvrs/$recorder/channels/$channel/tune").header(SESSION_HEADER, sessionId).post(EMPTY)
        val patient = http.newBuilder().readTimeout(TUNE_TIMEOUT_S, TimeUnit.SECONDS).build()
        return checkNotNull(execute(builder, allowNotFound = false, client = patient))
    }

    internal suspend fun livePlayer(sessionId: String): PlexLivePlayer {
        val about = headers()
        return PlexLivePlayer(http.playbackClient(base, about, token, sessionId), base, about.clientId)
    }

    /** Hub keys come from the server; only paths on this server may receive the token header. */
    private fun sameServerUrl(key: String): HttpUrl? {
        if (!key.startsWith("/") || key.startsWith("//")) return null
        val url = base.resolve(key) ?: return null
        return url.takeIf { it.scheme == base.scheme && it.host == base.host && it.port == base.port }
    }

    private suspend fun request(
        path: String,
        query: Map<String, String> = emptyMap(),
        pageStart: Int? = null,
        pageSize: Int = this.pageSize,
    ): Request.Builder {
        val url = base.newBuilder().addPathSegments(path).apply {
            query.forEach { (name, value) -> addQueryParameter(name, value) }
        }.build()
        val builder = headers().applyTo(Request.Builder().url(url), token)
        if (pageStart != null) {
            builder.header("X-Plex-Container-Start", pageStart.toString())
            builder.header("X-Plex-Container-Size", pageSize.toString())
        }
        return builder
    }

    private suspend fun fetch(
        path: String,
        query: Map<String, String> = emptyMap(),
        pageStart: Int? = null,
        pageSize: Int = this.pageSize,
    ): String = checkNotNull(execute(request(path, query, pageStart, pageSize), allowNotFound = false))

    private suspend fun fetchOrNull(path: String, query: Map<String, String> = emptyMap()): String? =
        execute(request(path, query), allowNotFound = true)

    private suspend fun execute(
        builder: Request.Builder,
        allowNotFound: Boolean,
        client: OkHttpClient = http,
    ): String? = coroutineScope {
        val request = builder.build()
        Log.d("PlexServer", "${request.method} ${request.url.encodedPath}")
        val call = client.newCall(request)
        val cancelWhenAbandoned = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                call.cancel()
            }
        }
        try {
            withContext(Dispatchers.IO) {
                call.execute().use { response ->
                    when {
                        response.code == 401 -> throw PlexUnauthorizedException()
                        response.code == 404 && allowNotFound -> null
                        !response.isSuccessful -> throw PlexRefusedException(response.code)
                        else -> response.body.string()
                    }
                }
            }
        } catch (e: IOException) {
            ensureActive()
            throw e
        } finally {
            cancelWhenAbandoned.cancel()
        }
    }

    private inline fun <T> parsing(block: () -> T): T = try {
        block()
    } catch (e: SerializationException) {
        throw IOException("Plex server sent an unreadable response")
    }
}

private val LIVE_GUIDE = Regex("""tv\.plex\.providers\.epg\.[\w.]+:\d+""")

private fun liveGuideName(body: String): String? {
    val container = (Json.parseToJsonElement(body) as? JsonObject)?.get("MediaContainer") as? JsonObject
    return (container?.get("MediaProvider") as? JsonArray).orEmpty()
        .firstNotNullOfOrNull { ((it as? JsonObject)?.get("identifier") as? JsonPrimitive)?.contentOrNull?.takeIf(LIVE_GUIDE::matches) }
}
