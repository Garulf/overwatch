package com.garulf.overwatch.plex.live

import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexRichDetail
import java.io.IOException
import okhttp3.OkHttpClient

/**
 * [together] is true when one answer has the programmes of every channel. Otherwise each channel costs a request.
 * [usesTuner] is true when a channel that plays takes one of the few tuners there are.
 */
internal enum class LiveOrigin(val together: Boolean, val usesTuner: Boolean) { FREE(false, false), TUNER(true, true), LOCAL(true, false) }

internal fun liveOrigins(free: Boolean, tuner: Boolean) = buildSet {
    if (free) {
        add(LiveOrigin.FREE)
        add(LiveOrigin.LOCAL)
    }
    if (tuner) add(LiveOrigin.TUNER)
}

internal data class LiveCategory(val id: String, val title: String, val origin: LiveOrigin = LiveOrigin.FREE)

/** [logo] is anything the image loader can show. [key] is what the channel's own source needs to find its programmes, and [stream] to play it. */
internal data class LiveChannel(
    val origin: LiveOrigin,
    val key: String,
    val stream: String,
    val title: String,
    val number: String? = null,
    val logo: Any? = null,
) {
    val id: String get() = "${origin.name}:$key"
}

/** [year] and [rich] are what the guide happens to say about it. Most of that is often missing. */
internal data class Programme(
    val title: String,
    val show: String?,
    val summary: String?,
    val startMs: Long,
    val endMs: Long,
    val picture: Any? = null,
    val kind: PlexKind? = null,
    val year: Int? = null,
    val rich: PlexRichDetail? = null,
) {
    fun isOn(nowMs: Long) = nowMs in startMs until endMs

    fun progress(nowMs: Long): Float = ((nowMs - startMs).toFloat() / (endMs - startMs)).coerceIn(0f, 1f)
}

/** How a channel is being watched, in the words a Plex server uses. */
internal enum class LiveState(val word: String) { PLAYING("playing"), PAUSED("paused"), BUFFERING("buffering") }

/**
 * Something to play. [convert] makes another address for a TV that can't play the first one, [report] has to hear
 * about it every few seconds, and [release] gives back whatever was reserved for it.
 */
internal class LiveStream(
    val url: String,
    val http: OkHttpClient,
    val convert: (() -> String)? = null,
    val report: suspend (LiveState) -> Unit = {},
    val release: suspend () -> Unit = {},
)

/** Why live channels can't be shown or played, in words for the screen. */
internal class LiveFailure(val reason: String, cause: Throwable? = null) : IOException(reason, cause)
