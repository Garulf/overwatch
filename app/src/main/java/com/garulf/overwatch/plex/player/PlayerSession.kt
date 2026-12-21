package com.garulf.overwatch.plex.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import com.garulf.overwatch.activity.WatchTimer
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexPlayback
import com.garulf.overwatch.plex.PlexTranscode
import com.garulf.overwatch.plex.PlexVersion
import com.garulf.overwatch.power.SleepTimer
import com.garulf.overwatch.profile.ProfileId
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(UnstableApi::class)
internal class PlayerSession(
    context: Context,
    val media: PlexPlayback,
    private val sync: PlaybackSync,
    private val scope: CoroutineScope,
    private val appScope: CoroutineScope,
    private val builtIn: BuiltInPlayer,
    val profile: ProfileId,
    val sleepTimer: SleepTimer,
    private val watchTimer: WatchTimer? = null,
    private val advanceChannel: (() -> Unit)? = null,
    private val exit: () -> Unit,
) : Player.Listener {
    val player = ExoPlayer.Builder(context)
        .setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(media.http)))
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()
    private val sessionId = UUID.randomUUID().toString()
    private val session = MediaSession.Builder(context, player).setId(sessionId).build()
    private val controls = object : BuiltInControls {
        override fun seek(positionMs: Long) = this@PlayerSession.seek(positionMs)
        override fun stop() = exit()
    }
    private var progress: PlaybackProgress? = null
    private var transcode: PlexTranscode? = null
    private var lastState = ""
    private var closed = false
    private var ticking: Job? = null
    private var selecting: Job? = null
    private var partStart = 0L
    private var ready = false
    private var prepared = false

    var version by mutableStateOf(media.versions.first())
        private set
    var part by mutableStateOf(version.parts.first())
        private set
    var selection by mutableStateOf(part.selection())
        private set
    var quality by mutableStateOf(Quality.ORIGINAL)
        private set
    var position by mutableLongStateOf(0L)
        private set
    var duration by mutableLongStateOf(media.item.durationMs ?: 0L)
        private set
    var playing by mutableStateOf(true)
        private set
    var buffering by mutableStateOf(true)
        private set
    var failed by mutableStateOf(false)
        private set
    var ended by mutableStateOf(false)
        private set
    var next by mutableStateOf<PlexItem?>(null)
    var stopAfterEpisode by mutableStateOf(false)
        private set
    val inFinalCredits get() = media.markers.inFinalCredits(position, duration)
    val autoNext get() = next?.takeUnless { stopAfterEpisode }
    var speed by mutableStateOf(1f)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    fun start(fromStart: Boolean, positionMs: Long? = null) {
        player.addListener(this)
        prepare(positionMs ?: media.item.resumePosition(fromStart))
        ticking = scope.launch {
            var ticks = 0
            while (isActive) {
                delay(500L)
                if (ready) {
                    readPosition()
                    if (++ticks % 20 == 0) report(force = true)
                    if (ticks % 120 == 0) watchTimer?.sample(profile, sessionId, player.isPlaying)
                }
            }
        }
    }

    private fun prepare(at: Long, resume: Boolean = true) {
        val location = version.locate(at)
        val target = version.parts[location.index]
        if (target != part) {
            part = target
            selection = part.selection()
        }
        startPart(location.startMs, location.offsetMs, resume)
    }

    private fun startPart(start: Long, offset: Long, resume: Boolean) {
        prepared = false
        ready = false
        buffering = true
        failed = false
        partStart = start
        position = start + offset
        stopTranscode()
        val builder = MediaItem.Builder().setMediaId(media.item.ratingKey)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(media.item.videoTitle).build())
        if (quality == Quality.ORIGINAL) {
            builder.setUri(part.url).withSubtitles(part)
        } else {
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
            val stream = media.transcode(version, part, quality.bitrate, quality.resolution, selection.audio, selection.subtitles)
            transcode = stream
            builder.setUri(stream.url).setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        player.setMediaItem(builder.build(), offset)
        player.playWhenReady = resume
        player.prepare()
        prepared = true
    }

    private fun stopTranscode() {
        val active = transcode ?: return
        transcode = null
        appScope.launch {
            try {
                withTimeoutOrNull(5000L) { active.stop() }
            } catch (_: IOException) {
            }
        }
    }

    override fun onTracksChanged(tracks: Tracks) {
        if (closed || tracks.isEmpty || transcode != null || failed) return
        if (!applyDirectTracks(player, part, selection.audio, selection.subtitles)) convert()
    }

    private fun convert() {
        val resume = player.playWhenReady
        quality = Quality.FULL_HD
        message = "Converting on your Plex server"
        startPart(partStart, (position - partStart).coerceAtLeast(0), resume)
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (!closed) watchTimer?.sample(profile, sessionId, isPlaying)
    }

    override fun onPlayerError(error: PlaybackException) {
        if (closed) return
        if (transcode == null && error.errorCode != PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) {
            convert()
        } else {
            failed = true
            buffering = false
            ready = false
            stopReporting()
            stopTranscode()
        }
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (closed || failed || ended) return
        playing = player.playWhenReady && player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE
        buffering = player.playbackState == Player.STATE_BUFFERING
        when (player.playbackState) {
            Player.STATE_IDLE -> {
                if (prepared && player.playerError == null) exit()
                return
            }
            Player.STATE_READY -> {
                if (version.parts.size == 1 && player.duration > 0) duration = player.duration
                ready = true
                message = null
                readPosition()
                if (progress == null) progress = sync.start(media::timeline)
            }
            Player.STATE_ENDED -> {
                val index = version.parts.indexOf(part)
                if (index < version.parts.lastIndex) {
                    val length = part.durationMs ?: player.duration.takeIf { it > 0 } ?: player.currentPosition
                    part = version.parts[index + 1]
                    selection = part.selection()
                    startPart(partStart + length, 0, player.playWhenReady)
                    return
                }
                ended = true
                ready = false
                position = duration.takeIf { it > 0 } ?: (partStart + player.currentPosition)
                stopReporting()
                stopTranscode()
                if (advanceChannel != null && !stopAfterEpisode) advanceChannel()
                else if (autoNext == null) exit()
                return
            }
        }
        report(force = events.contains(Player.EVENT_POSITION_DISCONTINUITY))
        publish()
    }

    private fun readPosition() {
        position = partStart + player.currentPosition.coerceAtLeast(0L)
        publish()
    }

    private fun publish() {
        if (closed) return
        val item = media.item
        val state = BuiltInState(
            sessionId, profile, item.ratingKey, item.grandparentRatingKey, item.videoTitle.take(240),
            duration.takeIf { it > 0 }, position, playing, buffering, speed,
        )
        builtIn.publish(state, controls)
    }

    private fun report(force: Boolean) {
        val state = when {
            !playing -> "paused"
            buffering -> "buffering"
            else -> "playing"
        }
        if (force || state != lastState) progress?.let {
            it.report(state, position, duration)
            lastState = state
        }
    }

    fun seek(at: Long) {
        val target = at.coerceIn(0L, duration.takeIf { it > 0 } ?: Long.MAX_VALUE)
        if (version.locate(target).index == version.parts.indexOf(part)) {
            position = target
            player.seekTo((target - partStart).coerceAtLeast(0))
        } else prepare(target, player.playWhenReady)
    }

    fun changeVersion(value: PlexVersion) {
        if (version == value) return
        version = value
        prepare(position, player.playWhenReady)
    }

    fun changeQuality(value: Quality) {
        if (quality == value) return
        quality = value
        startPart(partStart, position - partStart, player.playWhenReady)
    }

    fun changeSpeed(value: Float) {
        player.setPlaybackSpeed(value)
        speed = value
    }

    fun toggleStopAfterEpisode() {
        if ((media.item.kind == PlexKind.EPISODE || next != null) && !ended && !closed) stopAfterEpisode = !stopAfterEpisode
    }

    fun select(value: StreamChoice) {
        if (selection == value) return
        selecting?.cancel()
        val selectedPart = part
        selection = value
        selecting = scope.launch {
            try {
                media.selectStreams(selectedPart.id, value.audio, value.subtitles)
            } catch (_: IOException) {
                message = "Couldn't save the track selection on Plex"
            }
            if (part != selectedPart || closed || ended || failed) return@launch
            if (transcode != null) {
                startPart(partStart, position - partStart, player.playWhenReady)
            } else if (!applyDirectTracks(player, part, value.audio, value.subtitles)) convert()
        }
    }

    fun retry() {
        startPart(partStart, position - partStart, true)
    }

    private fun stopReporting() {
        progress?.stop(position, duration)
        progress = null
        lastState = ""
    }

    fun close(advancing: Boolean = false) {
        if (closed) return
        closed = true
        watchTimer?.sample(profile, sessionId, false)
        if (builtIn.current.value?.token == sessionId) builtIn.publish(null, null)
        selecting?.cancel()
        ticking?.cancel()
        if (ready) readPosition()
        if (advancing && inFinalCredits) position = duration
        stopReporting()
        session.release()
        player.release()
        stopTranscode()
    }
}
