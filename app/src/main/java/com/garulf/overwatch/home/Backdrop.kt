package com.garulf.overwatch.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.palette.graphics.Palette
import coil3.ImageLoader
import coil3.asDrawable
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import com.garulf.overwatch.apps.AppArtKey
import com.garulf.overwatch.apps.ArtKind
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class BackdropArt(val image: ImageBitmap, val glow: Color, val key: Any)

sealed interface BackdropSource {
    val key: Any
}

data class AppBackdrop(val app: LaunchableApp) : BackdropSource {
    override val key: Any get() = app.artKey(ArtKind.BANNER)
}

data class ImageBackdrop(val model: Any) : BackdropSource {
    override val key: Any get() = model
}

internal const val SAMPLE_WIDTH = 160
internal const val SAMPLE_HEIGHT = 90
private const val BLUR_RADIUS = 6
private const val CACHE_ENTRIES = 12
private const val SETTLE_MS = 120L
private const val CROSSFADE_MS = 300

class BackdropArtLoader(
    context: Context,
    imageLoader: ImageLoader,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
) {
    private val sampler = ArtSampler(context, imageLoader)
    private val cache = LruCache<Any, BackdropArt>(CACHE_ENTRIES)

    suspend fun load(source: BackdropSource): BackdropArt? {
        val key = source.key
        cache.get(key)?.let { return it }
        val art = withContext(worker) { render(source) } ?: return null
        cache.put(key, art)
        return art
    }

    private suspend fun render(source: BackdropSource): BackdropArt? {
        val sample = sampler.sample(source) ?: return null
        coroutineContext.ensureActive()
        val glow = glowColor(sample)
        coroutineContext.ensureActive()
        val pixels = IntArray(SAMPLE_WIDTH * SAMPLE_HEIGHT)
        sample.getPixels(pixels, 0, SAMPLE_WIDTH, 0, 0, SAMPLE_WIDTH, SAMPLE_HEIGHT)
        val blurred = boxBlur(pixels, SAMPLE_WIDTH, SAMPLE_HEIGHT, radius = BLUR_RADIUS)
        val baked = bakeBackdrop(blurred, SAMPLE_WIDTH, SAMPLE_HEIGHT)
        sample.setPixels(baked, 0, SAMPLE_WIDTH, 0, 0, SAMPLE_WIDTH, SAMPLE_HEIGHT)
        sample.setHasAlpha(false)
        return BackdropArt(sample.asImageBitmap(), glow, source.key)
    }

    private fun glowColor(bitmap: Bitmap): Color {
        val palette = Palette.from(bitmap).generate()
        val rgb = palette.vibrantSwatch?.rgb ?: palette.dominantSwatch?.rgb ?: return OverwatchColors.Accent
        return clampGlow(Color(rgb))
    }
}

/** Draws art small and centre-cropped, for reading its colours. */
internal class ArtSampler(private val context: Context, private val imageLoader: ImageLoader) {
    suspend fun sample(source: BackdropSource): Bitmap? {
        val drawable = when (source) {
            is AppBackdrop -> drawable(source.app.artKey(ArtKind.BANNER)) ?: drawable(source.app.artKey(ArtKind.ICON))
            is ImageBackdrop -> drawable(source.model)
        } ?: return null
        return drawCentreCropped(drawable)
    }

    private suspend fun drawable(key: Any): Drawable? {
        val result = imageLoader.execute(backdropRequest(context, key)) as? SuccessResult ?: return null
        val shared = result.image.asDrawable(context.resources)
        return shared.constantState?.newDrawable(context.resources)?.mutate() ?: shared
    }

    private fun drawCentreCropped(drawable: Drawable): Bitmap {
        val bitmap = Bitmap.createBitmap(SAMPLE_WIDTH, SAMPLE_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(OverwatchColors.Card.toArgb())
        val sourceWidth = drawable.intrinsicWidth.takeIf { it > 0 } ?: SAMPLE_WIDTH
        val sourceHeight = drawable.intrinsicHeight.takeIf { it > 0 } ?: SAMPLE_HEIGHT
        val scale = maxOf(SAMPLE_WIDTH.toFloat() / sourceWidth, SAMPLE_HEIGHT.toFloat() / sourceHeight)
        val width = (sourceWidth * scale).toInt()
        val height = (sourceHeight * scale).toInt()
        val left = (SAMPLE_WIDTH - width) / 2
        val top = (SAMPLE_HEIGHT - height) / 2
        drawable.setBounds(left, top, left + width, top + height)
        drawable.draw(canvas)
        return bitmap
    }
}

/**
 * The art is drawn into a software Canvas to sample it, which cannot draw hardware bitmaps. It is decoded
 * near the sample size and kept out of Coil's shared memory cache, which the shelf cards use for the same key.
 */
internal fun backdropRequest(context: Context, key: Any): ImageRequest =
    ImageRequest.Builder(context)
        .data(key)
        .allowHardware(false)
        .size(SAMPLE_WIDTH * 2, SAMPLE_HEIGHT * 2)
        .precision(Precision.INEXACT)
        .memoryCachePolicy(CachePolicy.DISABLED)
        .build()

@Composable
fun rememberBackdropArt(source: BackdropSource?, loader: BackdropArtLoader, enabled: Boolean): State<BackdropArt?> {
    val art = remember { mutableStateOf<BackdropArt?>(null) }
    LaunchedEffect(source?.key, enabled) {
        if (source == null || !enabled) {
            art.value = null
            return@LaunchedEffect
        }
        if (art.value != null) delay(SETTLE_MS)
        art.value = loader.load(source)
    }
    return art
}

@Composable
fun Backdrop(art: BackdropArt?, lowEffects: Boolean, modifier: Modifier = Modifier) {
    if (lowEffects) {
        Spacer(modifier.fillMaxSize().background(lowEffectsWash))
        return
    }
    val layers = rememberFadeLayers(art?.image)
    Spacer(modifier.fillMaxSize().graphicsLayer().drawBehind { drawLayers(layers.value) })
}

private val lowEffectsWash = Brush.verticalGradient(listOf(OverwatchColors.Slate, OverwatchColors.Deep))

private class FadeLayer(val image: ImageBitmap?) {
    val alpha = Animatable(0f)
}

/** The outgoing top layer stays under the incoming one; anything older is dropped. */
internal fun <T> layersWithIncoming(current: List<T>, incoming: T): List<T> = current.takeLast(1) + incoming

@Composable
private fun rememberFadeLayers(image: ImageBitmap?): State<List<FadeLayer>> {
    val layers = remember { mutableStateOf(emptyList<FadeLayer>()) }
    LaunchedEffect(image) {
        val outgoing = layers.value.lastOrNull()
        if (outgoing?.image === image) return@LaunchedEffect
        outgoing?.alpha?.snapTo(1f)
        val layer = FadeLayer(image)
        layers.value = layersWithIncoming(layers.value, layer)
        layer.alpha.animateTo(1f, tween(CROSSFADE_MS))
        layers.value = listOf(layer)
    }
    return layers
}

private fun DrawScope.drawLayers(layers: List<FadeLayer>) {
    if (layers.firstOrNull()?.alpha?.value != 1f) drawRect(OverwatchColors.Slate)
    layers.forEach { layer ->
        val image = layer.image
        if (image == null) drawRect(OverwatchColors.Slate, alpha = layer.alpha.value)
        else drawFilling(image, layer.alpha.value)
    }
}

private fun DrawScope.drawFilling(image: ImageBitmap, alpha: Float) {
    val scale = maxOf(size.width / image.width, size.height / image.height)
    val sourceWidth = (size.width / scale).roundToInt().coerceIn(1, image.width)
    val sourceHeight = (size.height / scale).roundToInt().coerceIn(1, image.height)
    drawImage(
        image = image,
        srcOffset = IntOffset((image.width - sourceWidth) / 2, (image.height - sourceHeight) / 2),
        srcSize = IntSize(sourceWidth, sourceHeight),
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        alpha = alpha,
        filterQuality = FilterQuality.Low,
    )
}
