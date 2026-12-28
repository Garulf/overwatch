package com.garulf.overwatch.cameras.ui

import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.VideoSize

internal class VideoScreen(private val view: View) {
    private var shape by mutableFloatStateOf(PICTURE_SHAPE)

    fun show(player: Player) {
        player.addListener(object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    shape = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                }
            }
        })
        when (view) {
            is SurfaceView -> player.setVideoSurfaceView(view)
            is TextureView -> player.setVideoTextureView(view)
        }
    }

    @Composable
    fun Picture(modifier: Modifier) {
        Box(modifier, contentAlignment = Alignment.Center) {
            key(view) { AndroidView(factory = { view }, Modifier.aspectRatio(shape)) }
        }
    }
}
