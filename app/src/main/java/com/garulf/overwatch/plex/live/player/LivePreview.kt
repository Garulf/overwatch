package com.garulf.overwatch.plex.live.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.garulf.overwatch.cameras.ui.VideoScreen
import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.LiveReleases
import com.garulf.overwatch.plex.live.LiveStream
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.CoroutineScope

internal const val PREVIEW_WAIT_MS = 800L
private const val MAX_WIDTH = 854
private const val MAX_HEIGHT = 480

/**
 * Plays the channel the guide rests on, small and without sound. When that fails the guide keeps its picture, so
 * nothing is said about it. A channel that needs a tuner is never played, because looking around would take it from
 * someone who is watching or recording.
 */
@OptIn(UnstableApi::class)
internal class LivePreview(
    private val context: Context,
    private val profile: ProfileId,
    private val scope: CoroutineScope,
    private val releases: LiveReleases,
    private val tune: suspend (LiveChannel) -> LiveStream,
) : Player.Listener, LiveScreen {
    private var screen: VideoScreen? = null
    private var wanted: LiveChannel? = null
    private var playing: LiveChannel? = null
    private var dial: LiveDial? = null
    private var player: ExoPlayer? = null

    /** The channel whose video can be seen. */
    var visible by mutableStateOf<LiveChannel?>(null)
        private set

    /** Plays on [screen] until it is closed. */
    fun open(screen: VideoScreen) {
        this.screen = screen
    }

    fun show(channel: LiveChannel?) {
        val next = channel?.takeUnless { it.origin.usesTuner }
        if (next == wanted) return
        stop()
        wanted = next ?: return
        dial = LiveDial(LiveTurn(profile, LiveList(ALL_CHANNELS, listOf(next)), next), scope, releases, this, tune).also { it.start(PREVIEW_WAIT_MS) }
    }

    /** Lets go of the stream and the decoder before it returns, so that the full screen player can have them. */
    fun stop() {
        wanted = null
        dial?.close()
        dial = null
    }

    fun close() {
        stop()
        player?.release()
        player = null
        screen = null
    }

    override fun play(channel: LiveChannel, stream: LiveStream) {
        playing = channel
        val video = player ?: silentPlayer().also { player = it }
        video.setMediaSource(stream.source(stream.url, channel.title))
        video.prepare()
        video.play()
    }

    override fun clear() {
        playing = null
        visible = null
        player?.stop()
        player?.clearMediaItems()
    }

    private fun silentPlayer(): ExoPlayer = ExoPlayer.Builder(context).build().apply {
        trackSelectionParameters = trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .setMaxVideoSize(MAX_WIDTH, MAX_HEIGHT)
            .build()
        addListener(this@LivePreview)
        screen?.show(this)
    }

    override fun onRenderedFirstFrame() {
        visible = playing
    }

    override fun onPlayerError(error: PlaybackException) {
        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            player?.seekToDefaultPosition()
            player?.prepare()
        } else {
            dial?.failed(LIVE_UNPLAYABLE)
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED) dial?.failed(LIVE_ENDED)
    }
}
