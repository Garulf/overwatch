package com.garulf.overwatch.home

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Big Picture lays out the TV viewport in CSS pixels at 1280 x 720.
private const val CSS_TO_DP = 0.75f

/**
 * Geometry of Home's Recent shelf. The first tile is always the wide hero; with [portraits] the
 * rest are portrait covers, otherwise every tile is hero-sized wide art.
 */
class ShelfLayout(viewportWidth: Dp, viewportHeight: Dp, private val portraits: Boolean = false) {
    val inset = viewportWidth * 0.028f
    private val visibleWidth = viewportWidth - inset * 2
    private val portraitPixels = when {
        viewportWidth <= 853.dp * CSS_TO_DP || viewportHeight <= 500.dp * CSS_TO_DP -> 110
        viewportWidth >= 1280.dp * CSS_TO_DP -> 172
        else -> 134
    }
    val portraitWidth = portraitPixels.dp * CSS_TO_DP
    val height = portraitWidth * 1.5f
    val heroWidth = height * (460f / 215f)
    val gap = 12.dp * CSS_TO_DP
    val dividerPadding = 4.dp * CSS_TO_DP
    val dividerHeight = minOf(height, 230.dp * CSS_TO_DP)
    private val dividerSpan = (gap + dividerPadding) * 2 + DIVIDER_WIDTH
    private val tileWidth = if (portraits) portraitWidth else heroWidth

    fun isHero(index: Int): Boolean = index == 0

    fun isWide(index: Int): Boolean = isHero(index) || !portraits

    fun width(index: Int): Dp = if (isHero(index)) heroWidth else tileWidth

    fun x(index: Int): Dp =
        if (isHero(index)) 0.dp else heroWidth + dividerSpan + (tileWidth + gap) * (index - 1)

    fun scroll(index: Int, count: Int): Dp {
        if (count <= 1 || index <= 0) return 0.dp
        val end = (x(count - 1) + tileWidth - visibleWidth).coerceAtLeast(0.dp)
        return (x(index) + tileWidth / 2 - visibleWidth / 2).coerceIn(0.dp, end)
    }

    fun selectedX(index: Int, count: Int): Dp = inset + x(index) - scroll(index, count)

    companion object {
        val DIVIDER_WIDTH = 2.dp * CSS_TO_DP
    }
}

val HomeShelf = ShelfLayout(960.dp, 540.dp)
