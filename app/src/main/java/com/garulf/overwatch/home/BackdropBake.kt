package com.garulf.overwatch.home

private const val BRIGHTNESS = 0.5f
private const val FADE_END = 0.6f
private const val DEEP = 0x0E141B
private const val BAND = 0x121C27

/**
 * Folds the dimming and the dark lower band into the blurred art, so Home draws its whole
 * backdrop as one opaque image. The art is strongest at the top edge and gone by
 * [FADE_END] of the height; below that the band runs from deep navy to the band colour.
 */
fun bakeBackdrop(blurred: IntArray, width: Int, height: Int): IntArray {
    require(blurred.size == width * height) { "blurred.size must be width * height" }
    return IntArray(blurred.size) { index ->
        val y = (index / width + 0.5f) / height
        blend(scale(blurred[index], BRIGHTNESS), band(y), fade(y)) or OPAQUE
    }
}

private const val OPAQUE = 0xFF000000.toInt()

/** How much of the band covers the art at height [y]: eases in so the top stays strong. */
private fun fade(y: Float): Float {
    val t = (y / FADE_END).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun band(y: Float): Int =
    if (y <= FADE_END) DEEP else blend(DEEP, BAND, (y - FADE_END) / (1f - FADE_END))

private fun scale(color: Int, factor: Float): Int {
    fun scaled(shift: Int) = (channel(color, shift) * factor).toInt()
    return (scaled(16) shl 16) or (scaled(8) shl 8) or scaled(0)
}

private fun blend(base: Int, over: Int, amount: Float): Int {
    fun mix(shift: Int) = (channel(base, shift) * (1f - amount) + channel(over, shift) * amount + 0.5f).toInt()
    return (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
}

private fun channel(color: Int, shift: Int): Int = (color shr shift) and 0xFF
