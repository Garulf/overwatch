package com.garulf.overwatch.cameras.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.lifecycleScope
import com.garulf.overwatch.OverwatchApp
import com.garulf.overwatch.cameras.Clip
import com.garulf.overwatch.cameras.FrigateSession
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.shelf.startedWithoutError
import com.garulf.overwatch.ui.WithInterfaceStyle
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val CAMERA = "camera"
private const val CLIP_ID = "clip"
private const val CLIP_START = "start"
private const val CLIP_END = "end"
private const val CLIP_TITLE = "title"

internal fun Context.openCamera(id: String) = startedWithoutError {
    startActivity(Intent(this, CameraActivity::class.java).putExtra(CAMERA, id))
}

internal fun Context.openClip(clip: Clip, title: String) = startedWithoutError {
    startActivity(
        Intent(this, CameraActivity::class.java)
            .putExtra(CAMERA, clip.camera)
            .putExtra(CLIP_ID, clip.id)
            .putExtra(CLIP_START, clip.start)
            .putExtra(CLIP_END, clip.end ?: Double.NaN)
            .putExtra(CLIP_TITLE, title),
    )
}

private fun Intent.clip(camera: String): Clip? {
    val id = getStringExtra(CLIP_ID) ?: return null
    val end = getDoubleExtra(CLIP_END, Double.NaN).takeUnless { it.isNaN() }
    return Clip(id, camera, getDoubleExtra(CLIP_START, 0.0), end, alert = false, thumb = null, objects = emptyList())
}

class CameraActivity : ComponentActivity() {
    private val app get() = (application as OverwatchApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(false)
        val access = app.cameraAccess
        val session = access.current.value
        val camera = intent.getStringExtra(CAMERA)
        if (savedInstanceState != null || camera == null || session == null) {
            finish()
            return
        }
        lifecycle.addObserver(app.openPlayers)
        window.decorView.windowInsetsController?.hide(WindowInsets.Type.systemBars())
        lifecycleScope.launch {
            access.current.first { it !== session }
            finish()
        }
        setContent {
            val allowed by access.current.collectAsState()
            val style by remember { app.settingsStore.settings.map { it.display.interfaceStyle } }
                .collectAsState(InterfaceStyle.BIG_PICTURE)
            OverwatchTheme {
                WithInterfaceStyle(style) {
                    Box(Modifier.fillMaxSize().background(Color.Black)) {
                        if (allowed === session) Content(session, camera)
                    }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun Content(session: FrigateSession, camera: String) {
        val clip = intent.clip(camera)
        if (clip == null) LiveCameras(app.cameraAccess, session, camera, ::finish)
        else ClipPlayer(session, clip, intent.getStringExtra(CLIP_TITLE).orEmpty(), ::finish)
    }

    override fun onStop() {
        super.onStop()
        finish()
    }
}
