package com.garulf.overwatch.cameras.ui

import android.content.Context
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.tv.material3.Text
import com.garulf.overwatch.cameras.CAMERA_SOUND
import com.garulf.overwatch.cameras.Clip
import com.garulf.overwatch.cameras.FrigateSession
import com.garulf.overwatch.ui.ProgressBar
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlinx.coroutines.delay

internal const val CLIP_MISSING = "Frigate has no recording for this clip."
internal const val CLIP_BROKEN = "Couldn't play this clip."
private const val JUMP_MS = 10_000L
private const val NOT_FOUND = 404
private const val PROGRESS_MS = 500L

@Composable
internal fun ClipPlayer(session: FrigateSession, clip: Clip, title: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val screen = remember { VideoScreen(SurfaceView(context)) }
    val player = remember { clipPlayer(context, session, clip) }
    var problem by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var paused by remember { mutableStateOf(false) }
    DisposableEffect(player) {
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                problem = clipProblem(error)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) onClose()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                paused = !playWhenReady
                view.keepScreenOn = playWhenReady
            }
        })
        screen.show(player)
        view.keepScreenOn = true
        player.prepare()
        onDispose {
            view.keepScreenOn = false
            player.release()
        }
    }
    LifecycleResumeEffect(player) {
        player.play()
        onPauseOrDispose { player.pause() }
    }
    LaunchedEffect(player) {
        while (true) {
            if (player.duration > 0) progress = player.currentPosition.toFloat() / player.duration
            delay(PROGRESS_MS)
        }
    }
    PlayerFrame(
        labelKey = paused,
        onKey = { key -> player.handle(key) },
        label = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(title, color = OverwatchColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                if (paused) Text("Paused", color = OverwatchColors.MenuIdle, fontSize = 14.sp)
            }
            ProgressBar(progress.coerceIn(0f, 1f))
        },
        repeating = JUMP_KEYS,
    ) {
        screen.Picture(Modifier.fillMaxSize())
        problem?.let { Notice(it) }
    }
}

private fun Player.handle(key: Key): Boolean {
    when (key) {
        Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause -> playWhenReady = !playWhenReady
        Key.MediaPlay -> play()
        Key.MediaPause -> pause()
        Key.DirectionLeft, Key.MediaRewind -> seekTo((currentPosition - JUMP_MS).coerceAtLeast(0))
        Key.DirectionRight, Key.MediaFastForward -> if (duration > 0) seekTo((currentPosition + JUMP_MS).coerceAtMost(duration))
        else -> return false
    }
    return true
}

@OptIn(UnstableApi::class)
private fun clipPlayer(context: Context, session: FrigateSession, clip: Clip): ExoPlayer =
    ExoPlayer.Builder(context)
        .setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(session.media)))
        .setAudioAttributes(CAMERA_SOUND, true)
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply {
            val url = session.clipUrl(clip, System.currentTimeMillis() / 1000)
            setMediaItem(MediaItem.Builder().setUri(url).setMimeType(MimeTypes.APPLICATION_M3U8).build())
        }

@OptIn(UnstableApi::class)
internal fun clipProblem(error: Throwable): String {
    val missing = generateSequence(error) { it.cause }
        .any { it is HttpDataSource.InvalidResponseCodeException && it.responseCode == NOT_FOUND }
    return if (missing) CLIP_MISSING else CLIP_BROKEN
}
