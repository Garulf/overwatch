package com.garulf.overwatch.plex.live

import java.io.IOException
import okhttp3.OkHttpClient

internal enum class LiveOrigin { FREE, TUNER }

internal data class LiveCategory(val id: String, val title: String)

/** [key] is what the channel's own source needs to find its programmes, and [stream] to play it. */
internal data class LiveChannel(
    val origin: LiveOrigin,
    val key: String,
    val stream: String,
    val title: String,
    val number: String? = null,
    val logo: String? = null,
) {
    val id: String get() = "${origin.name}:$key"
}

internal data class Programme(
    val title: String,
    val show: String?,
    val summary: String?,
    val startMs: Long,
    val endMs: Long,
    val picture: String? = null,
) {
    fun isOn(nowMs: Long) = nowMs in startMs until endMs

    fun progress(nowMs: Long): Float = ((nowMs - startMs).toFloat() / (endMs - startMs)).coerceIn(0f, 1f)
}

/** Something to play. [release] gives back whatever was reserved for it. */
internal class LiveStream(val url: String, val http: OkHttpClient, val release: suspend () -> Unit = {})

/** Why live channels can't be shown or played, in words for the screen. */
internal class LiveFailure(val reason: String, cause: Throwable? = null) : IOException(reason, cause)
