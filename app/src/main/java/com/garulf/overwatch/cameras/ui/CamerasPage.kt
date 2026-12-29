package com.garulf.overwatch.cameras.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.text.format.DateFormat
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.garulf.overwatch.cameras.Camera
import com.garulf.overwatch.cameras.CameraAccess
import com.garulf.overwatch.cameras.CameraPage
import com.garulf.overwatch.cameras.FrigateSession
import com.garulf.overwatch.cameras.LivePlayback
import com.garulf.overwatch.cameras.TileFeed
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

private const val LARGE_PICTURE = 480
private const val SMALL_PICTURE = 320
private const val THUMB_BYTES = 8L * 1024 * 1024

@Composable
internal fun CamerasPage(access: CameraAccess, session: FrigateSession, overlayOpen: Boolean, modifier: Modifier = Modifier, onOpenMenu: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val page = remember(session) { CameraPage(session, SystemClock::elapsedRealtime) }
    val turns = remember(session) { Mutex() }
    val images = remember(session) { clipImages(context, session) }
    DisposableEffect(images) {
        onDispose {
            images.memoryCache?.clear()
            images.shutdown()
        }
    }
    LaunchedEffect(page) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { access.whileOpen { page.watch(withClips = true) } }
    }
    var returnTo by remember { mutableStateOf<String?>(null) }
    LifecycleResumeEffect(access) {
        returnTo = access.lastViewed
        access.lastViewed = null
        onPauseOrDispose { returnTo = null }
    }
    val state by page.state.collectAsState()
    val overview by session.overview.collectAsState()
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(15_000)
            value = System.currentTimeMillis()
        }
    }
    val clockTime = remember(context) { clockFormat(context) }
    CamerasScreen(
        state = state,
        overlayOpen = overlayOpen,
        returnTo = returnTo,
        clipAge = { clipAge(it, now, clockTime) },
        thumb = { clip, modifier ->
            AsyncImage(session.thumbUrl(clip), contentDescription = null, images, modifier, contentScale = ContentScale.Crop)
        },
        tile = { camera ->
            val large = state.cameras.orEmpty().take(LARGE_TILES).any { it.id == camera.id }
            liveTile(page, session, camera, overview[camera.id], if (large) LARGE_PICTURE else SMALL_PICTURE, turns)
        },
        onOpenMenu = onOpenMenu,
        onOpenCamera = { context.openCamera(it.id) },
        onOpenClip = { clip ->
            val name = state.cameras.orEmpty().firstOrNull { it.id == clip.camera }?.name ?: clip.camera
            context.openClip(clip, "$name · ${clipAge(clip, now, clockTime)}")
        },
        modifier = modifier,
    )
}

@Composable
private fun liveTile(
    page: CameraPage,
    session: FrigateSession,
    camera: Camera,
    chosenStream: String?,
    height: Int,
    turns: Mutex,
): TileLook {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val stream = camera.overview(chosenStream)
    val screen = remember(session, camera.id) { VideoScreen(TextureView(context)) }
    val feed = remember(page, camera.id, stream, height) {
        TileFeed(
            video = LivePlayback(context, session, stream, sound = false, screen::show),
            still = { page.picture(camera.id, height) },
            clock = SystemClock::elapsedRealtime,
            turns = turns,
        )
    }
    LaunchedEffect(feed) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { page.play(camera.id, feed) }
    }
    val state by feed.state.collectAsState()
    return TileLook(state, SystemClock::elapsedRealtime) { modifier -> screen.Picture(modifier) }
}

internal suspend fun CameraPage.picture(camera: String, height: Int): ImageBitmap? {
    val bytes = still(camera, height) ?: return null
    return withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
}

private fun clipImages(context: Context, session: FrigateSession) = ImageLoader.Builder(context)
    .components { add(OkHttpNetworkFetcherFactory(callFactory = { session.media })) }
    .memoryCache { MemoryCache.Builder().maxSizeBytes(THUMB_BYTES).build() }
    .diskCache(null)
    .build()

private fun clockFormat(context: Context): (Long) -> String {
    val format = DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a")
    return { format.format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())) }
}
