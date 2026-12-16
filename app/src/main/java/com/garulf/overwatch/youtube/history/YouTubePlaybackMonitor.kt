package com.garulf.overwatch.youtube.history

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.garulf.overwatch.notify.OverwatchNotificationListener
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.sync.media.youtubeMediaId
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.play.YOUTUBE_TV_PACKAGE
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val INACTIVE_TIMEOUT_MS = 5 * 60_000L

private data class Launch(val video: YouTubeVideo, val profile: ProfileId, val at: Long)
private data class Viewer(val profile: ProfileId, val generation: Long, val lookup: Boolean)

@OptIn(ExperimentalCoroutinesApi::class)
internal class YouTubePlaybackMonitor(
    context: Context,
    private val scope: CoroutineScope,
    private val history: YouTubeHistory,
    private val activeProfile: () -> ProfileId?,
    private val candidates: suspend (ProfileId) -> List<YouTubeVideo>,
    private val lookup: suspend (ProfileId, String, String) -> List<YouTubeVideo>,
) {
    private val app = context.applicationContext
    private val listener = ComponentName(app, OverwatchNotificationListener::class.java)
    private val manager = app.getSystemService(MediaSessionManager::class.java)
    private val notifications = app.getSystemService(NotificationManager::class.java)
    private val launch = MutableStateFlow<Launch?>(null)

    fun stop() {
        launch.value = null
    }

    fun launched(video: YouTubeVideo, profile: ProfileId, launchedAtElapsedMs: Long) {
        launch.value = if (profile == activeProfile() && history.observe(profile).value.enabled) {
            Launch(video, profile, launchedAtElapsedMs)
        } else null
    }

    fun start(viewers: Flow<ProfileId?>) {
        scope.launch(Dispatchers.IO) {
            viewers.distinctUntilChanged().flatMapLatest { profile ->
                if (profile == null) flowOf(null) else history.observe(profile).map { state ->
                    if (state.enabled) Viewer(profile, state.generation, state.lookupEnabled) else null
                }
            }.distinctUntilChanged().collectLatest { viewer ->
                if (viewer == null) {
                    stop()
                    return@collectLatest
                }
                watch(viewer)
            }
        }
    }

    private fun eligible(viewer: Viewer): Boolean {
        val state = history.observe(viewer.profile).value
        return state.enabled && state.generation == viewer.generation && activeProfile() == viewer.profile &&
            notifications?.isNotificationListenerAccessGranted(listener) == true
    }

    private suspend fun watch(viewer: Viewer) {
        val since = SystemClock.elapsedRealtime()
        var confirmed: Pair<ObservedSession, YouTubeVideo>? = null
        val changes = controllers().distinctUntilChangedBy { it?.sessionToken }.flatMapLatest { player ->
            player?.changes() ?: flowOf(null)
        }
        combine(changes.playbackChanges(since), launch) { observed, pending -> observed to pending }
            .collectLatest { (observed, pending) ->
                val prior = confirmed
                confirmed = null
                if (observed == null) return@collectLatest
                try {
                    if (!eligible(viewer)) return@collectLatest
                    if (!observed.sample.playing) {
                        if (prior != null && observed.sample.paused && observed.sameItem(prior.first)) {
                            val entry = HistoryEntry(prior.second, observed.sample.positionMs, observed.sample.durationMs, System.currentTimeMillis())
                            history.record(viewer.profile, entry, viewer.generation)
                        }
                        return@collectLatest
                    }
                    val now = SystemClock.elapsedRealtime()
                    val known = pending?.takeIf {
                        it.profile == viewer.profile && now - it.at in 0 until LAUNCH_WINDOW_MS &&
                            observed.sample.matches(it.video)
                    }
                    val video = known?.video ?: discoverVideo(
                        observed,
                        lookupEnabled = viewer.lookup,
                        current = { if (eligible(viewer)) sessions()?.singleOrNull() else null },
                        local = { history.observe(viewer.profile).value.entries.map { it.video } + candidates(viewer.profile) },
                        lookup = { title, channel -> lookup(viewer.profile, title, channel) },
                    ) ?: return@collectLatest
                    followYouTubePlayback(
                        video,
                        launchedAtElapsedMs = known?.at ?: now,
                        active = { eligible(viewer) },
                        sessions = { sessions()?.takeIf { it.singleOrNull()?.token == observed.token } },
                        record = {
                            history.record(viewer.profile, it, viewer.generation)
                            confirmed = observed to video
                        },
                    )
                } catch (_: IOException) {
                    // A later media change will try again.
                } catch (_: SecurityException) {
                    // Android can revoke notification access between callbacks.
                }
            }
    }

    private fun controllers(): Flow<MediaController?> = callbackFlow<MediaController?> {
        val service = manager
        if (service == null) {
            close()
            return@callbackFlow
        }
        val handler = Handler(Looper.getMainLooper())
        fun select(players: List<MediaController>?) {
            trySend(players.orEmpty().singleOrNull { it.packageName == YOUTUBE_TV_PACKAGE })
        }
        val changed = MediaSessionManager.OnActiveSessionsChangedListener { select(it) }
        try {
            service.addOnActiveSessionsChangedListener(changed, listener, handler)
            select(service.getActiveSessions(listener))
        } catch (_: RuntimeException) {
            close()
        }
        awaitClose { runCatching { service.removeOnActiveSessionsChangedListener(changed) } }
    }.conflate()

    private fun MediaController.changes(): Flow<ObservedSession?> = callbackFlow<ObservedSession?> {
        fun refresh() {
            trySend(runCatching { observed() }.getOrNull())
        }
        val callback = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) = refresh()
            override fun onMetadataChanged(metadata: MediaMetadata?) = refresh()
            override fun onAudioInfoChanged(info: MediaController.PlaybackInfo) = refresh()
            override fun onSessionDestroyed() { trySend(null) }
        }
        try {
            registerCallback(callback, Handler(Looper.getMainLooper()))
            refresh()
        } catch (_: RuntimeException) {
            trySend(null)
            close()
        }
        awaitClose { runCatching { unregisterCallback(callback) } }
    }.conflate()

    private fun MediaController.observed(): ObservedSession? {
        if (playbackInfo?.playbackType != MediaController.PlaybackInfo.PLAYBACK_TYPE_LOCAL) return null
        val playback = playbackState ?: return null
        val sample = metadata?.sample(playback) ?: return null
        if (!sample.playing && !sample.paused) return null
        return ObservedSession(sessionToken, sample)
    }

    private fun sessions(): List<ObservedSession>? = runCatching {
        val controllers = manager?.getActiveSessions(listener)?.filter { it.packageName == YOUTUBE_TV_PACKAGE } ?: return null
        if (controllers.size > 1) return null
        controllers.mapNotNull { it.observed() }
    }.getOrNull()
}

private fun MediaMetadata.sample(state: PlaybackState) = PlaybackSample(
    title = getString(MediaMetadata.METADATA_KEY_TITLE),
    artist = getString(MediaMetadata.METADATA_KEY_ARTIST),
    positionMs = state.position,
    durationMs = getLong(MediaMetadata.METADATA_KEY_DURATION),
    playing = state.state == PlaybackState.STATE_PLAYING && state.playbackSpeed > 0f,
    videoId = suppliedVideoId(description.mediaId, description.mediaUri?.toString()),
    ad = getLong("android.media.metadata.ADVERTISEMENT") != 0L ||
        getLong("androidx.media3.common.MediaMetadata.IS_ADVERTISEMENT") != 0L,
    paused = state.state == PlaybackState.STATE_PAUSED,
    lastUpdateElapsedMs = state.lastPositionUpdateTime,
)

internal fun suppliedVideoId(raw: String?, uri: String?): String? {
    if (raw == null && uri == null) return null
    val ids = listOfNotNull(raw, uri).map { youtubeMediaId(it) ?: return "" }
    return ids.distinct().singleOrNull().orEmpty()
}

internal data class ObservedSession(val token: Any, val sample: PlaybackSample)

internal fun Flow<ObservedSession?>.playbackChanges(since: Long): Flow<ObservedSession?> =
    map { session ->
        session?.takeIf {
            val sample = it.sample
            !sample.ad && sample.durationMs in 1..MAX_PLAYBACK_MS && sample.positionMs in 0..sample.durationMs &&
                sample.lastUpdateElapsedMs !in 1L until since
        }
    }.distinctUntilChanged { before, after ->
        if (before == null || after == null) before == after
        else before.sameItem(after) && before.sample.playing == after.sample.playing
    }

internal suspend fun followYouTubePlayback(
    video: YouTubeVideo,
    launchedAtElapsedMs: Long,
    active: () -> Boolean,
    sessions: () -> List<ObservedSession>?,
    elapsed: () -> Long = SystemClock::elapsedRealtime,
    now: () -> Long = System::currentTimeMillis,
    record: suspend (HistoryEntry) -> Unit,
) {
    var matcher = PlaybackMatcher(video, launchedAtElapsedMs)
    var token: Any? = null
    var lastProgress = launchedAtElapsedMs
    delay(1_000)
    while (active()) {
        val time = elapsed()
        if (!matcher.confirmed && time - launchedAtElapsedMs >= LAUNCH_WINDOW_MS) return
        if (time - lastProgress >= INACTIVE_TIMEOUT_MS) return
        val visible = sessions() ?: return
        if (visible.size > 1) return
        val session = visible.singleOrNull()
        if (session == null) {
            if (matcher.confirmed) return
        } else {
            if (token != session.token) {
                if (matcher.confirmed) return
                matcher = PlaybackMatcher(video, launchedAtElapsedMs)
                token = session.token
            }
            if (matcher.confirmed && session.sample.ad) return
            val entry = matcher.sample(session.sample, time, now())
            if (entry != null) {
                currentCoroutineContext().ensureActive()
                if (!active()) return
                if (session.sample.playing) lastProgress = time
                record(entry)
            }
            if (matcher.finished) return
        }
        val sample = session?.sample
        val nearingEnd = sample != null && sample.playing && sample.durationMs - sample.positionMs < 15_000L
        delay(if (matcher.confirmed && !nearingEnd) 10_000L else 2_000L)
    }
}
