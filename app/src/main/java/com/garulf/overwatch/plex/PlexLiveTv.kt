package com.garulf.overwatch.plex

import java.util.UUID
import okhttp3.HttpUrl
import okhttp3.OkHttpClient

/** What a server says about its tuner. [refused] means this person's sign-in may not use it. */
class PlexLiveLookup internal constructor(val found: PlexLiveTv?, val refused: Boolean = false)

/**
 * A server's own live channels, asked for with one person's token. [guide] is the server's name for its guide,
 * and ends in the key of the recorder the tuner belongs to.
 */
class PlexLiveTv internal constructor(private val server: PlexServerClient, private val guide: String) {
    private val recorder = guide.substringAfterLast(':')

    suspend fun lineup(): String = server.live("$guide/lineups/dvr/channels")

    /** Everything that is on at some point between [fromSeconds] and [untilSeconds]. */
    suspend fun grid(fromSeconds: Long, untilSeconds: Long): String =
        // The comparison belongs to the parameter's name: beginsAt<=until.
        server.live("$guide/grid", mapOf("beginsAt<" to untilSeconds.toString(), "endsAt>" to fromSeconds.toString()))

    /** Takes a tuner. It answers once the channel is streaming, which takes about five seconds. */
    suspend fun tune(channel: String, sessionId: String): String = server.tune(recorder, channel, sessionId)

    /** Tells the server how the channel [path] is being watched. "stopped" is what gives its tuner back. */
    suspend fun report(sessionId: String, path: String, airing: String?, state: String, sinceMs: Long) {
        val query = buildMap {
            put("key", path)
            airing?.let { put("ratingKey", it) }
            put("state", state)
            put("time", "0")
            put("duration", "0")
            put("playbackTime", sinceMs.toString())
            if (state == STOPPED) put("continuing", "0")
        }
        server.timeline(sessionId, query)
    }

    suspend fun player(sessionId: String): PlexLivePlayer = server.livePlayer(sessionId)

    suspend fun stopConverting(sessionId: String, conversion: String) = server.stopTranscode(sessionId, conversion)

    companion object {
        const val STOPPED = "stopped"
    }
}

/** Plays tuned channels from their server and nowhere else. */
class PlexLivePlayer internal constructor(val http: OkHttpClient, private val base: HttpUrl, private val clientId: String) {
    /** The channel as the tuner receives it. */
    fun original(path: String): String = base.newBuilder()
        .addPathSegments("${path.trim('/')}/$clientId/index.m3u8")
        .addQueryParameter("offset", "-1.000000")
        .build().toString()

    /** The channel as H.264 and AAC, made by the server for a TV that can't play the original. */
    fun converted(path: String, conversion: String = UUID.randomUUID().toString()): String = base.newBuilder()
        .addPathSegments("video/:/transcode/universal/start.m3u8")
        .addQueryParameter("path", path)
        .addQueryParameter("mediaIndex", "0")
        .addQueryParameter("partIndex", "0")
        .addQueryParameter("session", conversion)
        .addQueryParameter("transcodeSessionId", conversion)
        .addQueryParameter("protocol", "hls")
        .addQueryParameter("directPlay", "0")
        .addQueryParameter("directStream", "0")
        .addQueryParameter("directStreamAudio", "0")
        .addQueryParameter("videoResolution", "1920x1080")
        .addQueryParameter("videoBitrate", "8000")
        .addQueryParameter("maxVideoBitrate", "8000")
        .addQueryParameter("subtitles", "none")
        .build().toString()
}
