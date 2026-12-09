package com.garulf.overwatch.home

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private const val HERO_ASPECT = 2.14f
private const val PORTRAIT_ASPECT = 2f / 3f

/**
 * Geometry of the Recent shelf: the first item is a fixed landscape hero, every other item a
 * portrait capsule of the same height, and a divider sits in the wider gap after the hero.
 */
class ShelfLayout(
    val height: Dp,
    val gap: Dp,
    val dividerGap: Dp,
) {
    val heroWidth: Dp = height * HERO_ASPECT
    val portraitWidth: Dp = height * PORTRAIT_ASPECT

    /** Horizontal space the divider takes, gaps included, between the hero and the first portrait. */
    val dividerSpan: Dp get() = dividerGap * 2 + DIVIDER_WIDTH

    fun isHero(index: Int): Boolean = index == 0

    fun width(index: Int): Dp = if (isHero(index)) heroWidth else portraitWidth

    /** Left edge of item [index] in the unscrolled row. */
    fun x(index: Int): Dp =
        if (isHero(index)) 0.dp else heroWidth + dividerSpan + (portraitWidth + gap) * (index - 1)

    /**
     * How far the row slides left with [selectedIndex] selected: the hero and the first portrait
     * stay put, and later portraits are brought into the first portrait's slot, so the hero
     * scrolls off to the left.
     */
    fun scroll(selectedIndex: Int): Dp = if (selectedIndex <= 1) 0.dp else x(selectedIndex) - x(1)

    /** Left edge of the selected item on screen, relative to the row's start. */
    fun selectedX(selectedIndex: Int): Dp = x(selectedIndex) - scroll(selectedIndex)

    companion object {
        val DIVIDER_WIDTH = 1.dp
    }
}

val HomeShelf = ShelfLayout(height = 215.dp, gap = 10.dp, dividerGap = 14.dp)
