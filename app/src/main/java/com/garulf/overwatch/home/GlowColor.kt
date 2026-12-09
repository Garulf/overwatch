package com.garulf.overwatch.home

import androidx.compose.ui.graphics.Color
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private const val MAX_LIGHTNESS = 0.45f
private const val MIN_SATURATION = 0.45f
private const val NEAR_GRAY_SATURATION = 0.15f

fun clampGlow(color: Color): Color {
    if (saturation(color) < NEAR_GRAY_SATURATION) return OverwatchColors.Accent
    return fromHsl(hue(color), max(saturation(color), MIN_SATURATION), min(lightness(color), MAX_LIGHTNESS))
}

fun lightness(color: Color): Float = (max(color.red, max(color.green, color.blue)) + min(color.red, min(color.green, color.blue))) / 2f

fun saturation(color: Color): Float {
    val high = max(color.red, max(color.green, color.blue))
    val low = min(color.red, min(color.green, color.blue))
    val l = (high + low) / 2f
    val delta = high - low
    return if (delta == 0f) 0f else delta / (1f - abs(2f * l - 1f))
}

fun hue(color: Color): Float {
    val high = max(color.red, max(color.green, color.blue))
    val low = min(color.red, min(color.green, color.blue))
    val delta = high - low
    if (delta == 0f) return 0f
    val sector = when (high) {
        color.red -> ((color.green - color.blue) / delta).mod(6f)
        color.green -> (color.blue - color.red) / delta + 2f
        else -> (color.red - color.green) / delta + 4f
    }
    return sector * 60f
}

private fun fromHsl(hue: Float, saturation: Float, lightness: Float): Color {
    val chroma = (1f - abs(2f * lightness - 1f)) * saturation
    val x = chroma * (1f - abs((hue / 60f).mod(2f) - 1f))
    val m = lightness - chroma / 2f
    val (r, g, b) = when ((hue / 60f).toInt().coerceIn(0, 5)) {
        0 -> Triple(chroma, x, 0f)
        1 -> Triple(x, chroma, 0f)
        2 -> Triple(0f, chroma, x)
        3 -> Triple(0f, x, chroma)
        4 -> Triple(x, 0f, chroma)
        else -> Triple(chroma, 0f, x)
    }
    return Color(r + m, g + m, b + m)
}
