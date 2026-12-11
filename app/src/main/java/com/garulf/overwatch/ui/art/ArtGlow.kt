package com.garulf.overwatch.ui.art

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil3.ImageLoader
import coil3.asDrawable
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import com.garulf.overwatch.home.clampGlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val SAMPLE_PX = 32
private const val CACHE_ENTRIES = 256

private val glowCache = LruCache<Any, Color>(CACHE_ENTRIES)

/**
 * The tint for a focused capsule's glow: transparent until known, then the art's vibrant (or dominant)
 * colour, or [fallback] when the art can't be read. The art is sampled at 32 px off the main thread,
 * once per model, and only while [enabled].
 */
@Composable
fun rememberArtGlow(model: Any?, imageLoader: ImageLoader, fallback: Color, enabled: Boolean): State<Color> {
    val context = LocalContext.current
    val glow = remember(model, fallback) { mutableStateOf(model?.let { glowCache.get(it) } ?: Color.Transparent) }
    LaunchedEffect(model, fallback, enabled) {
        if (!enabled || glow.value != Color.Transparent) return@LaunchedEffect
        glow.value = model?.let { artGlow(context, imageLoader, it) } ?: fallback
    }
    return glow
}

private suspend fun artGlow(context: Context, imageLoader: ImageLoader, model: Any): Color? {
    glowCache.get(model)?.let { return it }
    val request = ImageRequest.Builder(context)
        .data(model)
        .allowHardware(false)
        .size(SAMPLE_PX * 2)
        .precision(Precision.INEXACT)
        .memoryCachePolicy(CachePolicy.DISABLED)
        .build()
    val result = imageLoader.execute(request) as? SuccessResult ?: return null
    val color = withContext(Dispatchers.Default) {
        val sample = Bitmap.createBitmap(SAMPLE_PX, SAMPLE_PX, Bitmap.Config.ARGB_8888)
        val drawable = result.image.asDrawable(context.resources)
        drawable.setBounds(0, 0, SAMPLE_PX, SAMPLE_PX)
        drawable.draw(Canvas(sample))
        val palette = Palette.from(sample).generate()
        sample.recycle()
        val rgb = palette.vibrantSwatch?.rgb ?: palette.dominantSwatch?.rgb
        rgb?.let { clampGlow(Color(it)) }
    } ?: return null
    glowCache.put(model, color)
    return color
}
