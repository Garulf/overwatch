package com.garulf.overwatch.plex.live.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import com.garulf.overwatch.plex.live.LiveStream

/** A player whose sound pauses whatever else is playing. */
internal fun livePlayer(context: Context): ExoPlayer = ExoPlayer.Builder(context)
    .setAudioAttributes(
        AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
        true,
    )
    .setHandleAudioBecomingNoisy(true)
    .build()

/** What a player needs to play this stream from [url], which is its own address or the converted one. */
@OptIn(UnstableApi::class)
internal fun LiveStream.source(url: String, title: String): MediaSource {
    val item = MediaItem.Builder().setUri(url).setMimeType(MimeTypes.APPLICATION_M3U8)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
        .build()
    return DefaultMediaSourceFactory(OkHttpDataSource.Factory(http)).createMediaSource(item)
}

private val NETWORK_ERRORS = PlaybackException.ERROR_CODE_IO_UNSPECIFIED until PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
private val DRM_ERRORS = PlaybackException.ERROR_CODE_DRM_UNSPECIFIED..PlaybackException.ERROR_CODE_DRM_LICENSE_EXPIRED
private val UNSUPPORTED_ERRORS = setOf(
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
    PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
)

/** Whether the video didn't arrive, which says nothing about whether this TV can play it. */
internal fun PlaybackException.isDelivery(): Boolean = errorCode in NETWORK_ERRORS || errorCode == PlaybackException.ERROR_CODE_TIMEOUT

/** Whether this TV can never play the stream, however often it tries. */
internal fun PlaybackException.isFinal(): Boolean = errorCode in UNSUPPORTED_ERRORS || errorCode in DRM_ERRORS

/** Whether this TV has no way to show the picture or play the sound. */
internal fun Tracks.unplayable(): Boolean =
    listOf(C.TRACK_TYPE_VIDEO, C.TRACK_TYPE_AUDIO).any { containsType(it) && !isTypeSupported(it) }
