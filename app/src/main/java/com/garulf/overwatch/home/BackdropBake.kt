package com.garulf.overwatch.home

import kotlin.math.sqrt

private const val BRIGHTNESS = 0.35f
private const val WASH_TOP = 0.15f
private const val WASH_MID = 0.5f
private const val WASH_MID_AT = 0.6f
private const val SLATE = 0x172636
private const val GLOW_STRENGTH = 0.75f

private const val GLOW_CENTRE_X = 150f / 960f
private const val GLOW_CENTRE_Y = 285f / 540f
private const val GLOW_RADIUS_X = 300f / 960f
private const val GLOW_RADIUS_Y = 50f / 540f

/**
 * Folds the dimming, the slate wash and the shelf glow into the blurred art, so Home
 * draws its whole backdrop as one opaque image instead of three blended full-screen layers.
 * Positions are fractions of the 960x540 dp stage.
 */
fun bakeBackdrop(blurred: IntArray, width: Int, height: Int, glow: Int): IntArray {
    require(blurred.size == width * height) { "blurred.size must be width * height" }
    val glowAlpha = GLOW_STRENGTH * ((glow ushr 24) / 255f)
    return IntArray(blurred.size) { index ->
        val x = (index % width + 0.5f) / width
        val y = (index / width + 0.5f) / height
        var pixel = blend(scale(blurred[index], BRIGHTNESS), SLATE, wash(y))
        val glowAmount = glowAlpha * (1f - ellipseDistance(x, y)).coerceAtLeast(0f)
        if (glowAmount > 0f) pixel = blend(pixel, glow, glowAmount)
        pixel or OPAQUE
    }
}

private const val OPAQUE = 0xFF000000.toInt()

private fun wash(y: Float): Float =
    if (y <= WASH_MID_AT) {
        WASH_TOP + (WASH_MID - WASH_TOP) * (y / WASH_MID_AT)
    } else {
        WASH_MID + (1f - WASH_MID) * ((y - WASH_MID_AT) / (1f - WASH_MID_AT))
    }

private fun ellipseDistance(x: Float, y: Float): Float {
    val dx = (x - GLOW_CENTRE_X) / GLOW_RADIUS_X
    val dy = (y - GLOW_CENTRE_Y) / GLOW_RADIUS_Y
    return sqrt(dx * dx + dy * dy)
}

private fun scale(color: Int, factor: Float): Int {
    fun scaled(shift: Int) = (channel(color, shift) * factor).toInt()
    return (scaled(16) shl 16) or (scaled(8) shl 8) or scaled(0)
}

private fun blend(base: Int, over: Int, amount: Float): Int {
    fun mix(shift: Int) = (channel(base, shift) * (1f - amount) + channel(over, shift) * amount + 0.5f).toInt()
    return (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
}

private fun channel(color: Int, shift: Int): Int = (color shr shift) and 0xFF
