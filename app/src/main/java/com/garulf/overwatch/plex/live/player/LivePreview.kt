package com.garulf.overwatch.plex.live.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.garulf.overwatch.cameras.ui.VideoScreen
import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.LiveFailure
import com.garulf.overwatch.plex.live.LiveReleases
import com.garulf.overwatch.plex.live.LiveState
import com.garulf.overwatch.plex.live.LiveStream
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val PREVIEW_WAIT_MS = 800L
internal const val TUNER_WAIT_MS = 1_500L
internal const val TUNER_LIMIT_MS = 5 * 60 * 1000L
private const val REPORT_MS = 10_000L
private const val MAX_WIDTH = 854
private const val MAX_HEIGHT = 480

/**
 * Plays the channel the guide rests on in a small picture. When that fails the guide keeps its artwork, so nothing is
 * said about it. A tuner is only held for a while, because someone else may need it when the guide is left open.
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
    private var stream: LiveStream? = null
    private var opening: LiveOpening? = null
    private var handedOver: LiveOpening? = null
    private var dial: LiveDial? = null
    private var reporting: Job? = null
    private var player: ExoPlayer? = null

    /** The channel whose video can be seen. */
    var visible by mutableStateOf<LiveChannel?>(null)
        private set

    /** Whether a channel is playing, which can be heard before there is anything to see. */
    var running by mutableStateOf(false)
        private set

    /** Plays on [screen] until it is closed. */
    fun open(screen: VideoScreen) {
        this.screen = screen
    }

    fun show(channel: LiveChannel?) {
        if (channel == wanted) return
        stop()
        wanted = channel ?: return
        dial = LiveDial(LiveTurn(profile, LiveList(ALL_CHANNELS, listOf(channel)), channel), scope, releases, this, ::begin)
            .also { it.start(if (channel.origin.usesTuner) TUNER_WAIT_MS else PREVIEW_WAIT_MS) }
    }

    /** Lets go of the stream and the decoder before it returns, so that the full screen player can have them. */
    fun stop() {
        wanted = null
        dial?.close()
        dial = null
        opening = null
    }

    /** Stops, and leaves [channel] to the caller if it is being tuned or plays already. */
    fun handOver(channel: LiveChannel): LiveOpening? {
        val own = opening?.takeIf { it.channel == channel }
        if (own != null) {
            handedOver = own
            dial?.leave()
        }
        stop()
        return own
    }

    fun close() {
        stop()
        player?.release()
        player = null
        screen = null
    }

    private suspend fun begin(channel: LiveChannel): LiveStream {
        val own = LiveOpening(channel, releases, tune).also { opening = it }
        return try {
            own.stream()
        } catch (stop: CancellationException) {
            if (own != handedOver) own.giveBack()
            throw stop
        } catch (problem: LiveFailure) {
            opening = null
            throw problem
        }
    }

    override fun play(channel: LiveChannel, stream: LiveStream) {
        playing = channel
        this.stream = stream
        load(stream, stream.url)
        reporting = scope.launch { keep(channel) }
    }

    private fun load(stream: LiveStream, url: String) {
        val video = player ?: smallPlayer().also { player = it }
        video.setMediaSource(stream.source(url, playing?.title.orEmpty()))
        video.prepare()
        video.play()
    }

    private suspend fun keep(channel: LiveChannel) {
        var heldMs = 0L
        while (!channel.origin.usesTuner || heldMs < TUNER_LIMIT_MS) {
            dial?.report(if (player?.playbackState == Player.STATE_BUFFERING) LiveState.BUFFERING else LiveState.PLAYING)
            delay(REPORT_MS)
            heldMs += REPORT_MS
        }
        dial?.failed(LIVE_ENDED)
    }

    override fun clear() {
        reporting?.cancel()
        playing = null
        stream = null
        opening = null
        visible = null
        running = false
        player?.stop()
        player?.clearMediaItems()
    }

    private fun smallPlayer(): ExoPlayer = livePlayer(context).apply {
        trackSelectionParameters = trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .setMaxVideoSize(MAX_WIDTH, MAX_HEIGHT)
            .build()
        addListener(this@LivePreview)
        screen?.show(this)
    }

    /** Falls back to the version made by the server. Returns false when there is none or it is already playing. */
    private fun convert(): Boolean {
        val current = stream ?: return false
        val url = current.convert?.invoke() ?: return false
        stream = null
        load(current, url)
        return true
    }

    override fun onEvents(player: Player, events: Player.Events) {
        running = playing != null && player.isOn
    }

    override fun onRenderedFirstFrame() {
        visible = playing
    }

    override fun onTracksChanged(tracks: Tracks) {
        if (tracks.unplayable()) convert()
    }

    override fun onPlayerError(error: PlaybackException) {
        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            player?.seekToDefaultPosition()
            player?.prepare()
        } else if (!convert()) {
            dial?.failed(LIVE_UNPLAYABLE)
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED) dial?.failed(LIVE_ENDED)
    }
}
