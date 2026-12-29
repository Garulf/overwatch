package com.garulf.overwatch.next.stage

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Precision
import coil3.toBitmap
import com.garulf.overwatch.home.ArtSampler
import com.garulf.overwatch.home.BackdropSource
import com.garulf.overwatch.home.ImageBackdrop
import com.garulf.overwatch.home.SAMPLE_HEIGHT
import com.garulf.overwatch.home.SAMPLE_WIDTH
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextTokens
import com.garulf.overwatch.ui.theme.LocalAccent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val CACHED_ROOMS = 24
private const val SETTLE_MS = 150L
private const val FANART_WIDTH = 1280
private const val FANART_HEIGHT = 720

/** The room lit by [source]'s colours, and the picture itself when it is wide enough to fill the screen. */
internal class NextScene(val key: Any?, val lights: RoomLights, val fanart: ImageBitmap?)

/** Small bitmaps stretched over the screen: the lit room, and the same room fading out over a hero picture. */
internal class RoomLights(val room: ImageBitmap, val veil: ImageBitmap)

internal data class SceneStyle(val accent: Color, val tokens: NextTokens, val plain: Boolean)

class NextSceneLoader(
    private val context: Context,
    private val imageLoader: ImageLoader,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
) {
    private val sampler = ArtSampler(context, imageLoader)
    private val rooms = LruCache<Any, RoomLights>(CACHED_ROOMS)

    internal suspend fun load(source: BackdropSource?, style: SceneStyle): NextScene {
        val fanart = (source as? ImageBackdrop)?.let { picture(it.model) }
        return NextScene(source?.key, lights(source, style), fanart)
    }

    private suspend fun lights(source: BackdropSource?, style: SceneStyle): RoomLights {
        val key = source?.key to style
        rooms.get(key)?.let { return it }
        val sample = if (source == null || style.plain) null else withContext(worker) { sampler.sample(source) }
        val lights = withContext(worker) {
            val bias = when {
                style.plain -> null
                sample == null -> accentBias(style.accent, style.tokens.light)
                else -> biasOf(sample.pixels(), style.tokens.light)
            }
            val painted = paintRoom(SAMPLE_WIDTH, SAMPLE_HEIGHT, bias, style.tokens)
            RoomLights(painted.room.toImage(), painted.veil.toImage())
        }
        if (sample != null || source == null || style.plain) rooms.put(key, lights)
        return lights
    }

    private suspend fun picture(model: Any): ImageBitmap? {
        val request = ImageRequest.Builder(context)
            .data(model)
            .size(FANART_WIDTH, FANART_HEIGHT)
            .precision(Precision.INEXACT)
            .build()
        return (imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap()?.asImageBitmap()
    }
}

private fun Bitmap.pixels(): IntArray =
    IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

private fun IntArray.toImage(): ImageBitmap =
    Bitmap.createBitmap(this, SAMPLE_WIDTH, SAMPLE_HEIGHT, Bitmap.Config.ARGB_8888).asImageBitmap()

/** The scene for [source]. Quick moves between cards settle before the art loads. */
@Composable
internal fun rememberScene(source: BackdropSource?, loader: NextSceneLoader, lowEffects: Boolean): State<NextScene?> {
    val style = SceneStyle(LocalAccent.current, LocalNextTokens.current, plain = lowEffects)
    val scene = remember { mutableStateOf<NextScene?>(null) }
    LaunchedEffect(source?.key, style, loader) {
        if (scene.value != null) delay(SETTLE_MS)
        scene.value = loader.load(source, style)
    }
    return scene
}
