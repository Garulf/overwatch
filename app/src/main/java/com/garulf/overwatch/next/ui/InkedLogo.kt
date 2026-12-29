package com.garulf.overwatch.next.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import coil3.size.Size
import coil3.transform.Transformation

private const val VISIBLE_ALPHA = 128
private const val GREY_CHROMA = 0.12f
private const val PALE = 0.7f
private const val DARK = 0.3f
private const val PALE_SHARE = 0.05f
private const val OUTLINE_SHARE = 0.25f

/** Title logos are mostly white, made for dark pages. On a light one their white parts take [ink]. */
internal class InkedLogo(private val ink: Color) : Transformation() {
    override val cacheKey = "inked-${ink.toArgb()}"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val pixels = IntArray(input.width * input.height)
        input.getPixels(pixels, 0, input.width, 0, 0, input.width, input.height)
        val inked = inkLogo(pixels, ink.toArgb()) ?: return input
        return Bitmap.createBitmap(inked, input.width, input.height, Bitmap.Config.ARGB_8888)
    }
}

/** The logo's [pixels] with white and grey turned to [ink], or null when it already reads on a light page. */
internal fun inkLogo(pixels: IntArray, ink: Int): IntArray? {
    var visible = 0
    var pale = 0
    var dark = 0
    for (pixel in pixels) {
        if (pixel ushr 24 < VISIBLE_ALPHA) continue
        visible++
        if (chroma(pixel) > GREY_CHROMA) continue
        val value = high(pixel)
        if (value > PALE) pale++ else if (value < DARK) dark++
    }
    if (pale < visible * PALE_SHARE || pale == 0 || dark > pale * OUTLINE_SHARE) return null
    return IntArray(pixels.size) { blend(pixels[it], ink, whiteness(pixels[it])) }
}

private fun whiteness(pixel: Int): Float =
    (1f - ramp(GREY_CHROMA, 0.3f, chroma(pixel))) * ramp(DARK, PALE, high(pixel))

private fun blend(pixel: Int, ink: Int, amount: Float): Int {
    fun channel(shift: Int): Int {
        val from = pixel shr shift and 0xFF
        val to = ink shr shift and 0xFF
        return (from + (to - from) * amount).toInt() shl shift
    }
    return (pixel and 0xFF000000.toInt()) or channel(16) or channel(8) or channel(0)
}

private fun ramp(from: Float, to: Float, value: Float) = ((value - from) / (to - from)).coerceIn(0f, 1f)

private fun high(pixel: Int) = maxOf(pixel shr 16 and 0xFF, pixel shr 8 and 0xFF, pixel and 0xFF) / 255f

private fun chroma(pixel: Int) =
    high(pixel) - minOf(pixel shr 16 and 0xFF, pixel shr 8 and 0xFF, pixel and 0xFF) / 255f
