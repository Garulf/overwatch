package com.garulf.overwatch.plex.live.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.session.MediaSession
import androidx.media3.ui.DefaultTrackNameProvider
import com.garulf.overwatch.activity.WatchTimer
import com.garulf.overwatch.plex.live.GUIDE_SPAN_MS
import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.LiveGuide
import com.garulf.overwatch.plex.live.LiveReleases
import com.garulf.overwatch.plex.live.LiveState
import com.garulf.overwatch.plex.live.LiveStream
import com.garulf.overwatch.plex.live.Programme
import com.garulf.overwatch.plex.live.guideStart
import com.garulf.overwatch.power.SleepTimer
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal const val LIVE_UNPLAYABLE = "Couldn't play this channel."
internal const val LIVE_ENDED = "This channel stopped."

private const val TICK_MS = 500L
private const val TICKS_PER_SAMPLE = 120
private const val TICKS_PER_REPORT = 20
private const val BEHIND_MS = 20_000L

/** A way to hear or read the channel. */
internal class TrackChoice(val label: String, val selected: Boolean, val choose: () -> Unit)

/** What a player needs to play this stream from [url], which is its own address or the converted one. */
@OptIn(UnstableApi::class)
internal fun LiveStream.source(url: String, title: String): MediaSource {
    val item = MediaItem.Builder().setUri(url).setMimeType(MimeTypes.APPLICATION_M3U8)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
        .build()
    return DefaultMediaSourceFactory(OkHttpDataSource.Factory(http)).createMediaSource(item)
}

/** Plays live channels for as long as its page is open. Nothing about it is kept as watch progress. */
@OptIn(UnstableApi::class)
internal class LiveSession(
    context: Context,
    private val turn: LiveTurn,
    private val guide: LiveGuide,
    private val scope: CoroutineScope,
    releases: LiveReleases,
    val sleepTimer: SleepTimer,
    private val watchTimer: WatchTimer? = null,
    val favorites: Set<String> = emptySet(),
    private val exit: () -> Unit,
    tune: suspend (LiveChannel) -> LiveStream = guide::tune,
) : Player.Listener, LiveScreen {
    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()
    val dial = LiveDial(turn, scope, releases, this, tune)
    val profile get() = turn.profile
    val opened get() = turn.list

    private val sessionId = UUID.randomUUID().toString()
    private val session = MediaSession.Builder(context, player).setId(sessionId).build()
    private val names = DefaultTrackNameProvider(context.resources)
    private val window = Timeline.Window()
    private var ticking: Job? = null
    private var loaded = false
    private var covered = false
    private var stream: LiveStream? = null
    private var title = ""
    private var ticksToReport = 0
    private var closed = false

    var playing by mutableStateOf(true)
        private set
    var behind by mutableStateOf(false)
        private set
    private var tracks by mutableStateOf(Tracks.EMPTY)
    val audio: List<TrackChoice> get() = choices(C.TRACK_TYPE_AUDIO)
    val subtitles: List<TrackChoice>
        get() {
            val found = choices(C.TRACK_TYPE_TEXT)
            if (found.isEmpty()) return found
            return listOf(TrackChoice("Off", found.none { it.selected }, ::hideSubtitles)) + found
        }

    fun start() {
        player.addListener(this)
        dial.start()
        ticking = scope.launch {
            var ticks = 0
            while (isActive) {
                delay(TICK_MS)
                behind = isBehind()
                report()
                if (++ticks % TICKS_PER_SAMPLE == 0) watchTimer?.sample(profile, sessionId, player.isPlaying)
            }
        }
    }

    /** The lists to change channels in: the one this was started from, and the others that have channels. */
    suspend fun lists(): List<LiveList> {
        val all = guide.channels().value
        val others = listOf(LiveList(ALL_CHANNELS, all), LiveList(FAVORITE_CHANNELS, all.filter { it.id in favorites }))
        return (listOf(opened) + others.filter { it.channels.isNotEmpty() }).distinctBy { it.title }
    }

    /** What is on [channels] by id. A channel without a schedule has an empty one. */
    suspend fun programmes(channels: List<LiveChannel>, nowMs: Long): Map<String, List<Programme>> {
        val from = guideStart(nowMs)
        val found = guide.programmes(channels, from, from + GUIDE_SPAN_MS).value
        return channels.associate { it.id to found[it.id].orEmpty() }
    }

    override fun play(channel: LiveChannel, stream: LiveStream) {
        this.stream = stream
        title = channel.title
        ticksToReport = 0
        player.playWhenReady = !covered
        open(stream, stream.url)
    }

    private fun open(stream: LiveStream, url: String) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverrides().build()
        player.setMediaSource(stream.source(url, title))
        player.prepare()
        loaded = true
    }

    /** Falls back to the version made by the server. Returns false when there is none or it is already playing. */
    private fun convert(): Boolean {
        val current = stream ?: return false
        val url = current.convert?.invoke() ?: return false
        stream = null
        open(current, url)
        return true
    }

    private fun report() {
        if (!loaded || --ticksToReport > 0) return
        ticksToReport = TICKS_PER_REPORT
        dial.report(if (!playing) LiveState.PAUSED else if (player.playbackState == Player.STATE_BUFFERING) LiveState.BUFFERING else LiveState.PLAYING)
    }

    override fun clear() {
        loaded = false
        stream = null
        behind = false
        player.stop()
        player.clearMediaItems()
    }

    /** Something else is in front. A channel that is still being tuned stays silent until the person plays it. */
    fun cover() {
        covered = true
        player.pause()
    }

    fun uncover() {
        covered = false
    }

    fun toggle() {
        player.playWhenReady = !player.playWhenReady
    }

    fun backToLive() {
        player.seekToDefaultPosition()
        player.play()
    }

    private fun isBehind(): Boolean {
        val timeline = player.currentTimeline
        if (!loaded || timeline.isEmpty || !player.isCurrentMediaItemLive) return false
        return timeline.getWindow(player.currentMediaItemIndex, window).defaultPositionMs - player.currentPosition > BEHIND_MS
    }

    private fun choices(type: @C.TrackType Int): List<TrackChoice> = tracks.groups.filter { it.type == type }.flatMap { group ->
        (0 until group.length).filter { group.isTrackSupported(it) }.map { index ->
            TrackChoice(names.getTrackName(group.getTrackFormat(index)), group.isTrackSelected(index)) {
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(type, false)
                    .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index))
                    .build()
            }
        }
    }

    private fun hideSubtitles() {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
    }

    override fun onTracksChanged(tracks: Tracks) {
        this.tracks = tracks
        val unplayable = listOf(C.TRACK_TYPE_VIDEO, C.TRACK_TYPE_AUDIO).any { tracks.containsType(it) && !tracks.isTypeSupported(it) }
        if (!closed && unplayable) convert()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (!closed) watchTimer?.sample(profile, sessionId, isPlaying)
    }

    override fun onPlayerError(error: PlaybackException) {
        if (closed) return
        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            player.seekToDefaultPosition()
            player.prepare()
        } else if (!convert()) {
            dial.failed(LIVE_UNPLAYABLE)
        }
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (closed) return
        playing = player.playWhenReady && player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE
        if (!loaded) return
        when (player.playbackState) {
            Player.STATE_ENDED -> dial.failed(LIVE_ENDED)
            Player.STATE_IDLE -> if (player.playerError == null) exit()
        }
    }

    fun close() {
        if (closed) return
        closed = true
        watchTimer?.sample(profile, sessionId, false)
        ticking?.cancel()
        dial.close()
        session.release()
        player.release()
    }
}
