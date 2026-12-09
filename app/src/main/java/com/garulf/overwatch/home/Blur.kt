package com.garulf.overwatch.home

fun boxBlur(pixels: IntArray, width: Int, height: Int, radius: Int, passes: Int = 3): IntArray {
    require(pixels.size == width * height) { "pixels.size must be width * height" }
    if (radius <= 0 || width == 0 || height == 0) return pixels.copyOf()
    var current = pixels.copyOf()
    var scratch = IntArray(pixels.size)
    repeat(passes) {
        blurLines(current, scratch, lines = height, length = width, lineStride = width, step = 1, radius)
        blurLines(scratch, current, lines = width, length = height, lineStride = 1, step = width, radius)
    }
    for (i in current.indices) current[i] = (pixels[i] and ALPHA_MASK) or (current[i] and RGB_MASK)
    return current
}

private const val ALPHA_MASK = 0xFF000000.toInt()
private const val RGB_MASK = 0x00FFFFFF

private fun blurLines(
    source: IntArray,
    target: IntArray,
    lines: Int,
    length: Int,
    lineStride: Int,
    step: Int,
    radius: Int,
) {
    val window = 2 * radius + 1
    for (line in 0 until lines) {
        val start = line * lineStride
        fun at(position: Int) = source[start + position.coerceIn(0, length - 1) * step]

        var red = 0
        var green = 0
        var blue = 0
        for (offset in -radius..radius) {
            val color = at(offset)
            red += (color shr 16) and 0xFF
            green += (color shr 8) and 0xFF
            blue += color and 0xFF
        }
        for (position in 0 until length) {
            target[start + position * step] =
                (average(red, window) shl 16) or (average(green, window) shl 8) or average(blue, window)
            val leaving = at(position - radius)
            val entering = at(position + radius + 1)
            red += ((entering shr 16) and 0xFF) - ((leaving shr 16) and 0xFF)
            green += ((entering shr 8) and 0xFF) - ((leaving shr 8) and 0xFF)
            blue += (entering and 0xFF) - (leaving and 0xFF)
        }
    }
}

private fun average(sum: Int, count: Int) = (sum + count / 2) / count
