package com.garulf.overwatch.youtube.history

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import com.garulf.overwatch.notify.OverwatchNotificationListener
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.sync.media.youtubeMediaId
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.play.YOUTUBE_TV_PACKAGE
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

private const val INACTIVE_TIMEOUT_MS = 5 * 60_000L

internal class YouTubePlaybackMonitor(
    context: Context,
    private val scope: CoroutineScope,
    private val history: YouTubeHistory,
    private val activeProfile: () -> ProfileId?,
) {
    private val app = context.applicationContext
    private val listener = ComponentName(app, OverwatchNotificationListener::class.java)
    private var job: Job? = null

    @Synchronized
    fun stop() {
        job?.cancel()
        job = null
    }

    @Synchronized
    fun launched(video: YouTubeVideo, profile: ProfileId, launchedAtElapsedMs: Long) {
        stop()
        job = scope.launch(Dispatchers.IO) {
            try {
                if (activeProfile() != profile) return@launch
                val initial = history.current(profile)
                if (!initial.enabled) return@launch
                val state = history.observe(profile)
                followYouTubePlayback(
                    video,
                    launchedAtElapsedMs,
                    active = {
                        val current = state.value
                        current.enabled && current.generation == initial.generation && activeProfile() == profile
                    },
                    sessions = ::sessions,
                    record = { history.record(profile, it, initial.generation) },
                )
            } catch (_: IOException) {
                return@launch
            }
        }
    }

    private fun sessions(): List<ObservedSession>? = runCatching {
        val notifications = app.getSystemService(NotificationManager::class.java) ?: return null
        if (!notifications.isNotificationListenerAccessGranted(listener)) return null
        val manager = app.getSystemService(MediaSessionManager::class.java) ?: return null
        val controllers = manager.getActiveSessions(listener).filter { it.packageName == YOUTUBE_TV_PACKAGE }
        if (controllers.isEmpty()) return emptyList()
        val player = controllers.singleOrNull() ?: return null
        if (player.playbackInfo?.playbackType != MediaController.PlaybackInfo.PLAYBACK_TYPE_LOCAL) return null
        val playback = player.playbackState ?: return emptyList()
        val metadata = player.metadata ?: return emptyList()
        listOf(ObservedSession(player.sessionToken, metadata.sample(playback)))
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
