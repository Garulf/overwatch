package com.garulf.overwatch.next.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpSize
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.transformations
import coil3.size.Size
import coil3.transform.Transformation
import com.garulf.overwatch.next.theme.NextDark
import com.garulf.overwatch.next.theme.NextLight
import com.garulf.overwatch.ui.theme.contrast

private const val VISIBLE_ALPHA = 128
private const val READABLE = 1.6f
private const val LOST_SHARE = 0.25f
private const val SAMPLES = 2_000
private const val MARGIN = 0.14f
private const val DETAIL = 2

/** A channel's logo on a tile of its own, because most are white and made for dark pages while others are black. */
@Composable
internal fun LogoTile(logo: Any, size: DpSize, imageLoader: ImageLoader, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val (width, height) = with(LocalDensity.current) { size.width.roundToPx() to size.height.roundToPx() }
    val request = remember(logo, width, height) {
        ImageRequest.Builder(context).data(logo).size(width * DETAIL, height * DETAIL).transformations(PlatedLogo(width, height)).build()
    }
    AsyncImage(request, null, imageLoader, modifier.background(NextDark.room), contentScale = ContentScale.Crop)
}

/** Puts a logo without its empty margins on a plate it can be read on. */
private class PlatedLogo(private val width: Int, private val height: Int) : Transformation() {
    override val cacheKey = "plated-$width-$height"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val pixels = IntArray(input.width * input.height)
        input.getPixels(pixels, 0, input.width, 0, 0, input.width, input.height)
        val tile = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(tile)
        canvas.drawColor(plateFor(pixels).toArgb())
        val drawn = drawnPart(pixels, input.width) ?: return tile
        canvas.drawBitmap(input, drawn, placeOf(drawn), Paint(Paint.FILTER_BITMAP_FLAG))
        return tile
    }

    private fun placeOf(drawn: Rect): RectF {
        val margin = height * MARGIN
        val scale = minOf((width - 2 * margin) / drawn.width(), (height - 2 * margin) / drawn.height())
        val left = (width - drawn.width() * scale) / 2
        val top = (height - drawn.height() * scale) / 2
        return RectF(left, top, width - left, height - top)
    }
}

/** The dark plate, unless much of the logo would be lost on it and less on the light one. */
internal fun plateFor(pixels: IntArray): Color {
    val step = maxOf(1, pixels.size / SAMPLES)
    val visible = (pixels.indices step step).map { pixels[it] }.filter { it ushr 24 >= VISIBLE_ALPHA }.map { Color(it) }
    fun lostOn(plate: Color) = visible.count { contrast(it, plate) < READABLE }
    val lost = lostOn(NextDark.room)
    return if (lost > visible.size * LOST_SHARE && lostOn(NextLight.room) < lost) NextLight.room else NextDark.room
}

/** The part of a picture [width] pixels wide that isn't see-through, or null when all of it is. */
internal fun drawnPart(pixels: IntArray, width: Int): Rect? {
    val found = Rect(width, Int.MAX_VALUE, 0, 0)
    for (index in pixels.indices) {
        if (pixels[index] ushr 24 < VISIBLE_ALPHA) continue
        val x = index % width
        val y = index / width
        found.set(minOf(found.left, x), minOf(found.top, y), maxOf(found.right, x + 1), maxOf(found.bottom, y + 1))
    }
    return found.takeIf { it.right > 0 }
}
