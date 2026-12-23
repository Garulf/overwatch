package com.garulf.overwatch.stream

import kotlin.math.abs
import kotlin.math.roundToInt

private const val FIT_TOLERANCE = 0.02f
private const val RANKING_STEPS = 1000

internal data class RefreshMode(val id: Int, val refreshRate: Float)

/**
 * The mode to show [fps] in. A mode that already fits is kept, 59.94 Hz for 60 fps included, because switching blanks
 * the TV. Without any that fits, the current one stays too.
 */
internal fun pickMode(current: RefreshMode, available: List<RefreshMode>, fps: Int): RefreshMode {
    if (current.fits(fps)) return current
    return available.filter { it.fits(fps) }
        .minWithOrNull(compareBy<RefreshMode> { (it.mismatch(fps) * RANKING_STEPS).roundToInt() }.thenByDescending { it.refreshRate })
        ?: current
}

private fun RefreshMode.fits(fps: Int) = mismatch(fps) < FIT_TOLERANCE

/** How far the refresh rate is from showing every frame equally often, as a share of the frame rate. */
private fun RefreshMode.mismatch(fps: Int): Float {
    val refreshesPerFrame = refreshRate / fps
    return abs(refreshesPerFrame / refreshesPerFrame.roundToInt().coerceAtLeast(1) - 1)
}
