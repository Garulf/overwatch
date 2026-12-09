package com.garulf.overwatch.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.palette.graphics.Palette
import coil3.ImageLoader
import coil3.asDrawable
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.garulf.overwatch.apps.AppArtKey
import com.garulf.overwatch.apps.ArtKind
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class BackdropArt(val image: ImageBitmap, val glow: Color)

private const val SAMPLE_WIDTH = 160
private const val SAMPLE_HEIGHT = 90
private const val BLUR_RADIUS = 6
private const val CACHE_ENTRIES = 12
private const val SETTLE_MS = 120L
private const val CROSSFADE_MS = 300
private const val GLOW_FADE_MS = 450
private const val BACKDROP_BRIGHTNESS = 0.35f

class BackdropArtLoader(
    private val context: Context,
    private val imageLoader: ImageLoader,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
) {
    private val cache = LruCache<AppArtKey, BackdropArt>(CACHE_ENTRIES)

    fun cached(app: LaunchableApp): BackdropArt? = cache.get(app.artKey(ArtKind.BANNER))

    suspend fun load(app: LaunchableApp): BackdropArt? {
        val key = app.artKey(ArtKind.BANNER)
        cache.get(key)?.let { return it }
        val art = withContext(worker) { render(app) } ?: return null
        cache.put(key, art)
        return art
    }

    private suspend fun render(app: LaunchableApp): BackdropArt? {
        val drawable = drawable(app.artKey(ArtKind.BANNER)) ?: drawable(app.artKey(ArtKind.ICON)) ?: return null
        val sample = drawCentreCropped(drawable)
        coroutineContext.ensureActive()
        val glow = glowColor(sample)
        coroutineContext.ensureActive()
        val pixels = IntArray(SAMPLE_WIDTH * SAMPLE_HEIGHT)
        sample.getPixels(pixels, 0, SAMPLE_WIDTH, 0, 0, SAMPLE_WIDTH, SAMPLE_HEIGHT)
        val blurred = boxBlur(pixels, SAMPLE_WIDTH, SAMPLE_HEIGHT, radius = BLUR_RADIUS)
        sample.setPixels(blurred, 0, SAMPLE_WIDTH, 0, 0, SAMPLE_WIDTH, SAMPLE_HEIGHT)
        return BackdropArt(sample.asImageBitmap(), glow)
    }

    private suspend fun drawable(key: AppArtKey): Drawable? {
        val request = ImageRequest.Builder(context).data(key).build()
        val result = imageLoader.execute(request) as? SuccessResult ?: return null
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

    private fun glowColor(bitmap: Bitmap): Color {
        val palette = Palette.from(bitmap).generate()
        val rgb = palette.vibrantSwatch?.rgb ?: palette.dominantSwatch?.rgb ?: return OverwatchColors.Accent
        return Color(rgb)
    }
}

@Composable
fun rememberBackdropArt(app: LaunchableApp?, loader: BackdropArtLoader, enabled: Boolean): State<BackdropArt?> {
    val art = remember { mutableStateOf<BackdropArt?>(null) }
    LaunchedEffect(app?.artKey(ArtKind.BANNER), enabled) {
        if (app == null || !enabled) {
            art.value = null
            return@LaunchedEffect
        }
        loader.cached(app)?.let {
            art.value = it
            return@LaunchedEffect
        }
        delay(SETTLE_MS)
        loader.load(app)?.let { art.value = it }
    }
    return art
}

@Composable
fun Backdrop(art: BackdropArt?, lowEffects: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(OverwatchColors.Slate)) {
        if (lowEffects) {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(OverwatchColors.Slate, OverwatchColors.Deep)),
                ),
            )
            return@Box
        }
        Crossfade(targetState = art?.image, animationSpec = tween(CROSSFADE_MS), label = "backdrop") { image ->
            if (image != null) {
                Image(
                    bitmap = image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = dimmed,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to OverwatchColors.Slate.copy(alpha = 0.15f),
                    0.6f to OverwatchColors.Slate.copy(alpha = 0.5f),
                    1f to OverwatchColors.Slate,
                ),
            ),
        )
        ShelfGlow(art?.glow)
    }
}

private val dimmed = ColorFilter.colorMatrix(
    ColorMatrix().apply { setToScale(BACKDROP_BRIGHTNESS, BACKDROP_BRIGHTNESS, BACKDROP_BRIGHTNESS, 1f) },
)

@Composable
private fun ShelfGlow(color: Color?) {
    val glow by animateColorAsState(
        targetValue = color ?: Color.Transparent,
        animationSpec = tween(GLOW_FADE_MS),
        label = "glow",
    )
    Canvas(
        Modifier
            .offset(x = (-150).dp, y = 235.dp)
            .size(width = 600.dp, height = 100.dp),
    ) {
        val radius = size.width / 2
        scale(scaleX = 1f, scaleY = size.height / size.width) {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(glow.copy(alpha = glow.alpha * 0.75f), Color.Transparent),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
        }
    }
}
