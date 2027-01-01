package com.garulf.overwatch.plex

import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl
import okhttp3.OkHttpClient

data class PlexMarker(val type: String, val startMs: Long, val endMs: Long)

data class PlexChapter(val title: String, val startMs: Long)

data class PlexTrack(
    val id: Long,
    val kind: StreamKind,
    val label: String,
    val selected: Boolean,
    val language: String?,
    val codec: String?,
    val url: String?,
    val index: Int? = null,
)

data class PlexPart(
    val index: Int,
    val id: Long,
    val url: String,
    val durationMs: Long?,
    val tracks: List<PlexTrack>,
)

data class PlexVersion(val index: Int, val label: String, val parts: List<PlexPart>, val video: String? = null)

class PlexTranscode internal constructor(val url: String, private val stopSession: suspend () -> Unit) {
    suspend fun stop() = stopSession()
}

/** The media requests and progress updates must use the same server and Plex Home viewer. */
class PlexPlayback internal constructor(
    val detail: PlexDetail,
    val versions: List<PlexVersion>,
    val markers: List<PlexMarker>,
    val chapters: List<PlexChapter>,
    val http: OkHttpClient,
    private val server: PlexServerClient,
    private val base: HttpUrl,
    private val sessionId: String,
) {
    val item: PlexItem get() = detail.item

    suspend fun timeline(state: String, positionMs: Long, durationMs: Long) {
        val query = buildMap {
            put("key", "/library/metadata/${item.ratingKey}")
            put("ratingKey", item.ratingKey)
            put("state", state)
            put("time", positionMs.coerceAtLeast(0).toString())
            if (durationMs > 0) put("duration", durationMs.toString())
        }
        server.timeline(sessionId, query)
    }

    suspend fun selectStreams(partId: Long, audioStreamId: Long?, subtitleStreamId: Long?) =
        server.selectStreams(partId, audioStreamId, subtitleStreamId)

    fun transcode(
        version: PlexVersion,
        part: PlexPart,
        bitrateKbps: Int = 8000,
        resolution: String = "1920x1080",
        audioStreamId: Long? = null,
        subtitleStreamId: Long? = null,
    ): PlexTranscode {
        val id = UUID.randomUUID().toString()
        val subtitle = subtitleStreamId ?: part.tracks.firstOrNull { it.kind == StreamKind.SUBTITLE && it.selected }?.id
        val url = base.newBuilder()
            .addPathSegments("video/:/transcode/universal/start.m3u8")
            .addQueryParameter("path", "/library/metadata/${item.ratingKey}")
            .addQueryParameter("mediaIndex", version.index.toString())
            .addQueryParameter("partIndex", part.index.toString())
            .addQueryParameter("session", id)
            .addQueryParameter("transcodeSessionId", id)
            .addQueryParameter("protocol", "hls")
            .addQueryParameter("directPlay", "0")
            .addQueryParameter("directStream", "0")
            .addQueryParameter("directStreamAudio", "0")
            .addQueryParameter("videoResolution", resolution)
            .addQueryParameter("videoBitrate", bitrateKbps.toString())
            .addQueryParameter("maxVideoBitrate", bitrateKbps.toString())
            .addQueryParameter("subtitles", if (subtitle != null && subtitle > 0) "burn" else "none")
            .apply {
                audioStreamId?.let { addQueryParameter("audioStreamID", it.toString()) }
                subtitle?.let { addQueryParameter("subtitleStreamID", it.toString()) }
            }
            .build()
        return PlexTranscode(url.toString()) { server.stopTranscode(sessionId, id) }
    }
}

internal const val SESSION_HEADER = "X-Plex-Session-Identifier"

private const val HLS_PROFILE = "add-transcode-target(type=videoProfile&context=streaming&protocol=hls" +
    "&container=mpegts&videoCodec=h264&audioCodec=aac&replace=true)"

internal fun OkHttpClient.playbackClient(
    base: HttpUrl,
    headers: PlexHeaders,
    token: String,
    sessionId: String,
): OkHttpClient = newBuilder()
    .followRedirects(false)
    .readTimeout(45, TimeUnit.SECONDS)
    .addInterceptor { chain ->
        val request = chain.request()
        val url = request.url
        // A playlist can refer to absolute segment and key URLs.
        if (!url.isPlaybackUrl(base)) {
            throw IOException("Unexpected Plex media address")
        }
        val builder = headers.applyTo(request.newBuilder(), token)
            .removeHeader("Accept")
            .header(SESSION_HEADER, sessionId)
        if (url.encodedPath.endsWith("/transcode/universal/start.m3u8")) {
            builder.header("X-Plex-Client-Profile-Name", "Generic")
            builder.header("X-Plex-Client-Profile-Extra", HLS_PROFILE)
        }
        chain.proceed(builder.build())
    }
    .build()

private fun HttpUrl.isPlaybackUrl(base: HttpUrl): Boolean {
    if (scheme != base.scheme || host != base.host || port != base.port) return false
    return encodedPath.startsWith("/library/parts/") || encodedPath.startsWith("/library/streams/") ||
        encodedPath.startsWith("${base.encodedPath.trimEnd('/')}/livetv/sessions/") ||
        encodedPath.startsWith("${base.encodedPath.trimEnd('/')}/video/:/transcode/universal/")
}

internal fun ItemDto.toPlayback(
    server: PlexServerClient,
    base: HttpUrl,
    http: OkHttpClient,
    sessionId: String,
): PlexPlayback? {
    val detail = toDetail() ?: return null
    val item = detail.item
    if (item.kind != PlexKind.MOVIE && item.kind != PlexKind.EPISODE) return null
    val versions = media.mapIndexedNotNull { index, version -> version.playableVersion(index, base) }
    if (versions.isEmpty()) return null
    val skips = markers.mapNotNull { marker ->
        val start = marker.startTimeOffset ?: return@mapNotNull null
        val end = marker.endTimeOffset ?: return@mapNotNull null
        if (start < 0 || end <= start) return@mapNotNull null
        PlexMarker(marker.type, start, end)
    }.sortedBy { it.startMs }
    val chapterList = chapters.mapIndexedNotNull { index, chapter ->
        val start = chapter.startTimeOffset?.takeIf { it >= 0 } ?: return@mapIndexedNotNull null
        val title = chapter.tag?.takeIf { it.isNotBlank() } ?: chapter.title?.takeIf { it.isNotBlank() }
        PlexChapter(title ?: "Chapter ${index + 1}", start)
    }.sortedBy { it.startMs }
    return PlexPlayback(detail, versions, skips, chapterList, http, server, base, sessionId)
}

private fun MediaDto.playableVersion(index: Int, base: HttpUrl): PlexVersion? {
    if (parts.isEmpty()) return null
    // Dropping a single bad part would change both the film and its resume offsets.
    val mediaParts = parts.mapIndexed { partIndex, part ->
        val url = base.mediaUrl(part.key, "parts", part.id) ?: return null
        val tracks = part.streams.mapNotNull { it.playableTrack(base) }
        PlexPart(partIndex, part.id, url, part.duration?.takeIf { it > 0 }, tracks)
    }
    val video = videoBadge()
    val label = listOfNotNull(video, videoCodec?.uppercase(), audioCodec?.uppercase(), bitrate?.let { "$it kbps" })
        .joinToString(" · ").ifEmpty { "Version ${index + 1}" }
    return PlexVersion(index, label, mediaParts, video)
}

private fun StreamDto.playableTrack(base: HttpUrl): PlexTrack? {
    val stream = toStream() ?: return null
    val url = if (key == null) null else base.mediaUrl(key, "streams", id) ?: return null
    return PlexTrack(id, stream.kind, stream.label, selected, languageTag ?: languageCode, codec, url, index)
}

private fun HttpUrl.mediaUrl(key: String?, kind: String, id: Long): String? {
    if (key == null || !key.startsWith("/library/$kind/")) return null
    val url = resolve(key) ?: return null
    if (url.queryParameterNames.any { it.equals("X-Plex-Token", ignoreCase = true) }) return null
    val path = url.pathSegments
    if (path.size < 3 || path[0] != "library" || path[1] != kind || path[2].substringBefore('.') != id.toString()) return null
    return url.toString()
}
