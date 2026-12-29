package com.garulf.overwatch.next.stage

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.garulf.overwatch.next.theme.NextTokens
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** The two light colours the art throws on the room: one from the top right, one from the bottom left. */
internal data class Bias(val primary: Color, val secondary: Color, val strength: Float = 1f)

private const val BINS = 24
private const val BIN_DEGREES = 360f / BINS
private const val MIN_CHROMA = 0.1f
private const val NEUTRAL_CHROMA = 0.02f
private const val NEUTRAL_HUE = 220f
private const val SECOND_HUE_BINS = 3
private const val SECOND_HUE_SHARE = 0.2f
private const val HUE_SHIFT = 30f
private const val ACCENT_STRENGTH = 0.35f

private data class Tone(val saturation: Float, val lightness: Float)

private class Tones(val primary: Tone, val secondary: Tone, val neutralSaturation: Float)

private val darkTones = Tones(Tone(0.56f, 0.37f), Tone(0.55f, 0.28f), neutralSaturation = 0.12f)
private val lightTones = Tones(Tone(0.62f, 0.76f), Tone(0.55f, 0.80f), neutralSaturation = 0.18f)

internal fun accentBias(accent: Color, light: Boolean): Bias {
    val glow = if (light) accent.daylight() else accent
    return Bias(glow, glow, ACCENT_STRENGTH)
}

/** This colour as light falling on a light room. */
internal fun Color.daylight(): Color {
    val high = maxOf(red, green, blue)
    val low = minOf(red, green, blue)
    if (high == low) return Color.hsl(0f, 0f, lightTones.primary.lightness)
    val saturation = (high - low) / (1f - abs(high + low - 1f))
    return Color.hsl(hueOf(red, green, blue), saturation.coerceIn(0f, 1f), lightTones.primary.lightness)
}

private fun hueOf(red: Float, green: Float, blue: Float): Float {
    val high = maxOf(red, green, blue)
    val chroma = high - minOf(red, green, blue)
    val sector = when (high) {
        red -> (green - blue) / chroma
        green -> 2f + (blue - red) / chroma
        else -> 4f + (red - green) / chroma
    }
    return (sector * 60f + 360f) % 360f
}

internal fun biasOf(pixels: IntArray, light: Boolean): Bias {
    val tones = if (light) lightTones else darkTones
    val hues = HueHistogram(pixels)
    if (hues.meanChroma < NEUTRAL_CHROMA) {
        val tone = tones.neutralSaturation
        return Bias(
            Color.hsl(NEUTRAL_HUE, tone, tones.primary.lightness),
            Color.hsl(NEUTRAL_HUE, tone, tones.secondary.lightness),
        )
    }
    return Bias(
        Color.hsl(hues.primary, tones.primary.saturation, tones.primary.lightness),
        Color.hsl(hues.secondary, tones.secondary.saturation, tones.secondary.lightness),
    )
}

private class HueHistogram(pixels: IntArray) {
    private val weights = FloatArray(BINS)
    private val east = FloatArray(BINS)
    private val north = FloatArray(BINS)
    val meanChroma: Float

    init {
        var total = 0f
        for (pixel in pixels) total += add(pixel)
        meanChroma = if (pixels.isEmpty()) 0f else total / pixels.size
    }

    private val scores = FloatArray(BINS) { weights[it] + (weights[wrap(it - 1)] + weights[wrap(it + 1)]) / 2 }
    private val top = scores.indices.maxBy { scores[it] }

    val primary: Float = hueAround(top)
    val secondary: Float = scores.indices
        .filter { distance(it, top) >= SECOND_HUE_BINS }
        .maxBy { scores[it] }
        .takeIf { scores[it] >= scores[top] * SECOND_HUE_SHARE }
        ?.let(::hueAround)
        ?: ((primary + HUE_SHIFT) % 360f)

    private fun add(pixel: Int): Float {
        val red = (pixel shr 16 and 0xFF) / 255f
        val green = (pixel shr 8 and 0xFF) / 255f
        val blue = (pixel and 0xFF) / 255f
        val high = maxOf(red, green, blue)
        val chroma = high - minOf(red, green, blue)
        if (chroma < MIN_CHROMA) return 0f
        val hue = hueOf(red, green, blue)
        val bin = (hue / BIN_DEGREES).toInt().coerceAtMost(BINS - 1)
        val radians = hue / 180f * PI.toFloat()
        weights[bin] += chroma
        east[bin] += chroma * cos(radians)
        north[bin] += chroma * sin(radians)
        return chroma
    }

    private fun hueAround(bin: Int): Float {
        val near = intArrayOf(wrap(bin - 1), bin, wrap(bin + 1))
        val x = near.sumOf { east[it].toDouble() }
        val y = near.sumOf { north[it].toDouble() }
        return ((atan2(y, x) / PI * 180.0 + 360.0) % 360.0).toFloat()
    }

    private fun wrap(bin: Int) = (bin + BINS) % BINS

    private fun distance(a: Int, b: Int): Int = abs(a - b).let { min(it, BINS - it) }
}

private const val ASPECT = 16f / 9f
private const val PRIMARY_REACH = 1.25f
private const val SECONDARY_REACH = 1.15f

private fun smooth(from: Float, to: Float, value: Float): Float {
    val t = ((value - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

/** The room's colour at a point, with [x] and [y] running 0 to 1 from the top left. */
internal fun roomColor(x: Float, y: Float, bias: Bias?, tokens: NextTokens): Color {
    if (bias == null) return tokens.room
    val opacity = tokens.glowOpacity * bias.strength
    val primary = 1 - smooth(0f, PRIMARY_REACH, hypot((1 - x) * ASPECT, y))
    val secondary = 1 - smooth(0f, SECONDARY_REACH, hypot(x * ASPECT, 1 - y))
    return lerp(lerp(tokens.room, bias.primary, primary * opacity), bias.secondary, secondary * opacity)
}

/**
 * How much of a full-screen picture shows at a point: all of it at the right, little behind the bar and the text.
 * Dark words need more cover from dark art than pale words do.
 */
internal fun heroVisibility(x: Float, y: Float, light: Boolean): Float {
    val across = if (light) 0.04f + 0.96f * smooth(0.3f, 0.74f, x) else 0.12f + 0.88f * smooth(0.21f, 0.69f, x)
    val top = if (light) smooth(0.08f, 0.34f, y) else 0.25f + 0.75f * smooth(0.04f, 0.3f, y)
    val bottom = 1f - smooth(0.55f, 1f, y)
    return across * top * bottom
}

internal class RoomPixels(val room: IntArray, val veil: IntArray)

internal fun paintRoom(width: Int, height: Int, bias: Bias?, tokens: NextTokens): RoomPixels {
    val room = IntArray(width * height)
    val veil = IntArray(width * height)
    for (row in 0 until height) {
        val y = row / (height - 1f)
        for (column in 0 until width) {
            val x = column / (width - 1f)
            val color = roomColor(x, y, bias, tokens)
            val index = row * width + column
            room[index] = color.toArgb()
            veil[index] = color.copy(alpha = 1f - heroVisibility(x, y, tokens.light)).toArgb()
        }
    }
    return RoomPixels(room, veil)
}
