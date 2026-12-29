package com.garulf.overwatch.next.weather

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path

/**
 * Points spread evenly from left to right, each with a height between 0 and 1. The line through them never
 * rises above or falls below its neighbouring points, so it can't suggest a temperature nobody forecast.
 */
internal class TemperatureCurve(val heights: List<Float>) {
    private val slopes = heights.indices.map { index ->
        val before = heights.getOrNull(index - 1)?.let { heights[index] - it }
        val after = heights.getOrNull(index + 1)?.let { it - heights[index] }
        when {
            before == null || after == null || before * after <= 0f -> 0f
            else -> 2 * before * after / (before + after)
        }
    }

    /** The line around column [index], reaching the middle of the column on each side. */
    fun around(index: Int, columnWidth: Float, y: (Float) -> Float): Path = Path().apply {
        val first = (index - 1).coerceAtLeast(0)
        val last = (index + 1).coerceAtMost(heights.lastIndex)
        fun point(at: Int) = Offset(columnWidth * (at - index + 0.5f), y(heights[at]))
        point(first).let { moveTo(it.x, it.y) }
        for (at in first until last) {
            val start = point(at)
            val end = point(at + 1)
            cubicTo(
                start.x + columnWidth / 3, y(heights[at] + slopes[at] / 3),
                end.x - columnWidth / 3, y(heights[at + 1] - slopes[at + 1] / 3),
                end.x, end.y,
            )
        }
    }
}

/** Curves that share one scale, so highs and lows can be drawn over each other. */
internal fun temperatureCurves(vararg lines: List<Int>): List<TemperatureCurve> {
    val lowest = lines.minOf { it.min() }
    val range = lines.maxOf { it.max() } - lowest
    return lines.map { line -> TemperatureCurve(line.map { if (range == 0) 0.5f else (it - lowest).toFloat() / range }) }
}
