package com.garulf.overwatch.status

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch

internal const val MUSIC_ASSISTANT = "com.garulf.musicassistanttv"
private const val STATUS_ACTION = "$MUSIC_ASSISTANT.action.STATUS"
private const val PUBLISH_STATUS = "$MUSIC_ASSISTANT.permission.PUBLISH_STATUS"
private const val TIMEOUT_MS = 15_000L

internal data class MusicStatus(
    val fullScreen: Boolean = false,
    val localPlaying: Boolean = false,
    val track: String? = null,
)

internal fun Scene.withMusic(music: MusicStatus) = copy(
    blocked = blocked || music.fullScreen,
    playing = playing && (!music.localPlaying || otherMedia),
    hasTrack = music.track != null,
)

internal class MusicStatusReceiver(
    private val overlayHeightPx: () -> Int = { 0 },
    private val update: (MusicStatus, Long) -> Unit,
) : BroadcastReceiver() {
    private var latest = -1L

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != STATUS_ACTION) return
        val sentAt = intent.getLongExtra("sent_at", -1L)
        val age = SystemClock.elapsedRealtime() - sentAt
        if (sentAt < 0 || sentAt < latest || age !in 0L until TIMEOUT_MS) return
        val screen = intent.getStringExtra("screen")
        if (screen != "browse" && screen != "player" && screen != "background") return
        latest = sentAt
        if (isOrderedBroadcast) resultCode = overlayHeightPx()
        val title = intent.getStringExtra("title").orEmpty().trim()
        val artist = intent.getStringExtra("artist").orEmpty().trim()
        val track = when {
            title.isBlank() -> null
            artist.isBlank() -> title
            else -> "$title  ·  $artist"
        }
        update(MusicStatus(screen == "player", intent.getBooleanExtra("local_playing", false), track), TIMEOUT_MS - age)
    }
}

internal fun Context.musicAssistantStatus(overlayHeightPx: () -> Int): Flow<MusicStatus> = callbackFlow {
    var expiry: Job? = null
    val receiver = MusicStatusReceiver(overlayHeightPx) { status, remaining ->
        expiry?.cancel()
        trySend(status)
        expiry = launch(Dispatchers.Main.immediate) {
            delay(remaining)
            trySend(MusicStatus())
        }
    }
    ContextCompat.registerReceiver(
        this@musicAssistantStatus, receiver, IntentFilter(STATUS_ACTION),
        PUBLISH_STATUS, null, ContextCompat.RECEIVER_EXPORTED,
    )
    awaitClose { unregisterReceiver(receiver) }
}
