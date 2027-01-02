package com.garulf.overwatch.plex.live.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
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

/** Whether it plays, or will as soon as it has loaded. */
internal val Player.isOn: Boolean
    get() = playWhenReady && playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE

/** Whether this TV has no way to show the picture or play the sound. */
internal fun Tracks.unplayable(): Boolean =
    listOf(C.TRACK_TYPE_VIDEO, C.TRACK_TYPE_AUDIO).any { containsType(it) && !isTypeSupported(it) }
