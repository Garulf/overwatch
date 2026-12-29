package com.garulf.overwatch.cameras.ui

import android.os.SystemClock
import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Text
import com.garulf.overwatch.cameras.Camera
import com.garulf.overwatch.cameras.CameraAccess
import com.garulf.overwatch.cameras.CameraPage
import com.garulf.overwatch.cameras.CameraPageState
import com.garulf.overwatch.cameras.FrigateSession
import com.garulf.overwatch.cameras.LivePlayback
import com.garulf.overwatch.cameras.TileFeed
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.ui.InInterfaceStyle
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex

private const val LABEL_MS = 3_000L
private const val FULL_PICTURE = 1080
internal const val CAMERA_PLAYER_TAG = "camera-player"
internal const val CAMERA_LABEL_TAG = "camera-label"
internal val JUMP_KEYS = setOf(Key.DirectionLeft, Key.DirectionRight)
private val LABEL_BACKGROUND = Color.Black.copy(alpha = 0.6f)

internal fun List<Camera>.neighbor(id: String, step: Int): Camera? {
    val index = indexOfFirst { it.id == id }
    return if (index < 0) firstOrNull() else this[(index + step).mod(size)]
}

@Composable
internal fun LiveCameras(access: CameraAccess, session: FrigateSession, first: String, onClose: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current
    val page = remember(session) { CameraPage(session, SystemClock::elapsedRealtime) }
    LaunchedEffect(page) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { access.whileOpen { page.watch(withClips = false) } }
    }
    val state by page.state.collectAsState()
    val overview by session.overview.collectAsState()
    LiveCameraScreen(
        state = state,
        first = first,
        look = { fullScreenLook(page, session, it, overview[it.id]) },
        onViewed = { access.lastViewed = it },
        onClose = onClose,
    )
}

@Composable
private fun fullScreenLook(page: CameraPage, session: FrigateSession, camera: Camera, chosenStream: String?): TileLook {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val view = LocalView.current
    val stream = camera.fullScreen(chosenStream)
    val screen = remember(camera.id) { VideoScreen(SurfaceView(context)) }
    val feed = remember(page, camera.id, stream) {
        TileFeed(
            video = LivePlayback(context, session, stream, sound = true, screen::show),
            still = { page.picture(camera.id, FULL_PICTURE) },
            clock = SystemClock::elapsedRealtime,
            turns = Mutex(),
            keepTryingDecoder = true,
        )
    }
    LaunchedEffect(feed) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { page.play(camera.id, feed) }
    }
    val state by feed.state.collectAsState()
    DisposableEffect(state.live) {
        view.keepScreenOn = state.live
        onDispose { view.keepScreenOn = false }
    }
    return TileLook(state, SystemClock::elapsedRealtime) { screen.Picture(it) }
}

@Composable
internal fun LiveCameraScreen(
    state: CameraPageState,
    first: String,
    look: @Composable (Camera) -> TileLook,
    onViewed: (String) -> Unit,
    onClose: () -> Unit,
) {
    var current by remember { mutableStateOf(first) }
    val cameras = state.cameras.orEmpty()
    val camera = cameras.firstOrNull { it.id == current }
    LaunchedEffect(current) { onViewed(current) }
    LaunchedEffect(state.cameras) { if (state.cameras != null && camera == null) onClose() }
    val shown = if (camera == null || camera.off) null else key(camera.id) { look(camera) }
    PlayerFrame(
        labelKey = current,
        onKey = { key ->
            when (key) {
                Key.DirectionLeft -> cameras.neighbor(current, -1)?.let { current = it.id } != null
                Key.DirectionRight -> cameras.neighbor(current, 1)?.let { current = it.id } != null
                else -> false
            }
        },
        label = { if (camera != null) LiveLabel(camera, shown) },
    ) {
        when {
            camera == null -> state.error?.let { Notice(it) }
            camera.off -> Notice(CAMERA_OFF)
            shown != null -> CameraPicture(shown, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun LiveLabel(camera: Camera, look: TileLook?) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(camera.name, color = OverwatchColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Medium)
        if (look != null) PictureLabel(look)
    }
}

@Composable
internal fun PlayerFrame(
    labelKey: Any?,
    onKey: (Key) -> Boolean,
    label: @Composable () -> Unit,
    repeating: Set<Key> = emptySet(),
    picture: @Composable BoxScope.() -> Unit,
) {
    val focus = remember { FocusRequester() }
    var presses by remember { mutableIntStateOf(0) }
    var labelShown by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { focus.requestFocusIfAttached() }
    LaunchedEffect(labelKey, presses) {
        labelShown = true
        delay(LABEL_MS)
        labelShown = false
    }
    Box(
        Modifier
            .testTag(CAMERA_PLAYER_TAG)
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .onPreviewKeyEvent { event ->
                val held = event.nativeKeyEvent.repeatCount > 0
                when {
                    event.type != KeyEventType.KeyDown -> false
                    held && event.key !in repeating -> true
                    else -> {
                        presses++
                        onKey(event.key)
                    }
                }
            }
            .focusable(),
    ) {
        picture()
        if (labelShown) {
            InInterfaceStyle {
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().labelBar().testTag(CAMERA_LABEL_TAG),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) { label() }
            }
        }
    }
}

@Composable
private fun Modifier.labelBar(): Modifier =
    if (interfaceStyle() == InterfaceStyle.NEXT) background(LABEL_SHADE).padding(start = SAFE_X, end = SAFE_X, top = 60.dp, bottom = 34.dp)
    else background(LABEL_BACKGROUND).padding(horizontal = 27.dp, vertical = 14.dp)
