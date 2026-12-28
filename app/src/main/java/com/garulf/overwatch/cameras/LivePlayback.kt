package com.garulf.overwatch.cameras

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.text.SubtitleParser
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private const val BUFFER_MS = 15_000
private const val START_BUFFER_MS = 150
private const val RESUME_BUFFER_MS = 500
private const val CHECK_MS = 500L
private const val BEHIND_MS = 3_000L
private const val CAUGHT_UP_MS = 1_000L
private const val LOST_MS = 10_000L
private const val CATCH_UP_SPEED = 1.2f

internal enum class VideoEnd { NO_DECODER, FAILED }

internal fun interface VideoFeed {
    suspend fun play(onFrame: () -> Unit): VideoEnd
}

@OptIn(UnstableApi::class)
private val decodesH265 by lazy {
    try {
        MediaCodecUtil.getDecoderInfo(MimeTypes.VIDEO_H265, false, false)?.hardwareAccelerated == true
    } catch (_: MediaCodecUtil.DecoderQueryException) {
        false
    }
}

@OptIn(UnstableApi::class)
internal class LivePlayback(
    private val context: Context,
    private val session: FrigateSession,
    private val stream: LiveStream,
    private val sound: Boolean,
    private val attach: (ExoPlayer) -> Unit,
) : VideoFeed {
    override suspend fun play(onFrame: () -> Unit): VideoEnd {
        val player = ExoPlayer.Builder(context).setLoadControl(shortBuffers()).build()
        val ended = CompletableDeferred<VideoEnd>()
        try {
            player.addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() = onFrame()

                override fun onPlayerError(error: PlaybackException) {
                    ended.complete(if (error.isDecoderProblem()) VideoEnd.NO_DECODER else VideoEnd.FAILED)
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) ended.complete(VideoEnd.FAILED)
                }
            })
            if (sound) player.setAudioAttributes(CAMERA_SOUND, true)
            attach(player)
            player.setMediaSource(source())
            player.playWhenReady = true
            player.prepare()
            return coroutineScope {
                val following = launch { player.followLive(ended) }
                ended.await().also { following.cancel() }
            }
        } finally {
            player.release()
        }
    }

    private suspend fun ExoPlayer.followLive(ended: CompletableDeferred<VideoEnd>) {
        while (true) {
            delay(CHECK_MS)
            val behind = totalBufferedDuration
            when {
                behind > LOST_MS -> ended.complete(VideoEnd.FAILED)
                behind > BEHIND_MS -> setPlaybackSpeed(CATCH_UP_SPEED)
                behind < CAUGHT_UP_MS -> setPlaybackSpeed(1f)
            }
        }
    }

    private fun source(): MediaSource {
        val request = session.liveRequest(stream)
        val live = DataSource.Factory { LiveDataSource(session.media, request, liveCodecs(decodesH265, sound)) }
        val fragments = ExtractorsFactory { arrayOf(FragmentedMp4Extractor(SubtitleParser.Factory.UNSUPPORTED)) }
        return ProgressiveMediaSource.Factory(live, fragments)
            .setLoadErrorHandlingPolicy(NoRetries)
            .createMediaSource(MediaItem.fromUri(request.url.toString()))
    }

    private fun shortBuffers() = DefaultLoadControl.Builder()
        .setBufferDurationsMs(BUFFER_MS, BUFFER_MS, START_BUFFER_MS, RESUME_BUFFER_MS)
        .setPrioritizeTimeOverSizeThresholds(true)
        .build()
}

@OptIn(UnstableApi::class)
internal object NoRetries : DefaultLoadErrorHandlingPolicy(0) {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo) = C.TIME_UNSET
}

internal val CAMERA_SOUND: AudioAttributes =
    AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()

internal fun PlaybackException.isDecoderProblem() =
    errorCode in PlaybackException.ERROR_CODE_DECODER_INIT_FAILED..PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED
