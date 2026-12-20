package com.garulf.overwatch.status

import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.theme.OverwatchColors
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal fun validCamera(url: String): Boolean {
    if (url.isEmpty()) return true
    val parsed = url.toHttpUrlOrNull() ?: return false
    return parsed.username.isEmpty() && parsed.password.isEmpty() && parsed.fragment == null
}

@Composable
internal fun DoorbellCamera(url: String) {
    var failed by remember { mutableStateOf(false) }
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    DisposableEffect(url) { onDispose { player?.release() } }
    Box(Modifier.fillMaxWidth().padding(top = 48.dp, end = 20.dp), contentAlignment = Alignment.TopEnd) {
        Column(Modifier.fillMaxWidth(.30f).background(OverwatchColors.Deep).padding(6.dp)) {
            Text(if (failed) "Doorbell · Camera unavailable" else "Doorbell · Live", color = Color.White)
            AndroidView(
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black),
                factory = { context ->
                    val texture = TextureView(context)
                    player = ExoPlayer.Builder(context).build().apply {
                        volume = 0f
                        setVideoTextureView(texture)
                        addListener(object : Player.Listener {
                            override fun onPlayerError(error: PlaybackException) { failed = true }
                        })
                        setMediaItem(MediaItem.Builder().setUri(url).setMimeType(MimeTypes.APPLICATION_M3U8).build())
                        prepare()
                        play()
                    }
                    texture
                },
            )
        }
    }
}
