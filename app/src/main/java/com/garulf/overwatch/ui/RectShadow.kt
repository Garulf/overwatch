package com.garulf.overwatch.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * A blurred rectangle shadow drawn from gradients, so it costs a few draw calls at any size.
 * Compose's dropShadow rasterizes and blurs a bitmap on the CPU instead.
 */
class RectShadow(
    val color: Color,
    val blurRadius: Dp,
    val spread: Dp = 0.dp,
    val offset: DpOffset = DpOffset(0.dp, 0.dp),
)

private const val REACH_IN_SIGMAS = 3f
private const val GRADIENT_STOPS = 8

internal class ShadowSlices(val shape: Rect, val outer: Rect, val core: Rect, val reach: Float, val sigma: Float) {
    val cornerDistance: Float get() = min(core.left - shape.left, core.top - shape.top)
}

internal fun blurSigma(radius: Float): Float = if (radius <= 0f) 0f else radius * 0.57735f + 0.5f

internal fun shadowSlices(size: Size, blurRadius: Float, spread: Float, offset: Offset): ShadowSlices {
    val shape = Rect(offset, size).inflate(spread)
    val sigma = blurSigma(blurRadius)
    val reach = REACH_IN_SIGMAS * sigma
    val centre = shape.center
    val core = Rect(
        left = min(shape.left + reach, centre.x).roundToInt().toFloat(),
        top = min(shape.top + reach, centre.y).roundToInt().toFloat(),
        right = max(shape.right - reach, centre.x).roundToInt().toFloat(),
        bottom = max(shape.bottom - reach, centre.y).roundToInt().toFloat(),
    )
    val outer = shape.inflate(reach)
    val wholePixelOuter = Rect(floor(outer.left), floor(outer.top), ceil(outer.right), ceil(outer.bottom))
    return ShadowSlices(shape, wholePixelOuter, core, reach, sigma)
}

/** Opacity of a blurred edge at [distanceInside] the shape (negative is outside). */
internal fun edgeAlpha(distanceInside: Float, sigma: Float): Float {
    if (sigma <= 0f) return if (distanceInside >= 0f) 1f else 0f
    return 0.5f * (1f + erf(distanceInside / (sigma * sqrt(2f))))
}

private fun erf(x: Float): Float {
    val t = 1f / (1f + 0.3275911f * abs(x))
    val poly = t * (0.2548296f + t * (-0.28449672f + t * (1.4214138f + t * (-1.4531521f + t * 1.0614054f))))
    val magnitude = 1f - poly * exp(-x * x)
    return if (x < 0f) -magnitude else magnitude
}

internal fun CacheDrawScope.shadowPainter(shadow: RectShadow): DrawScope.() -> Unit {
    val painter = fadingShadowPainter(shadow)
    return { painter(1f) }
}

/** Like [shadowPainter], with the opacity chosen at draw time so a fade needs no new brushes. */
internal fun CacheDrawScope.fadingShadowPainter(shadow: RectShadow): DrawScope.(alpha: Float) -> Unit {
    val slices = shadowSlices(
        size = size,
        blurRadius = shadow.blurRadius.toPx(),
        spread = shadow.spread.toPx(),
        offset = Offset(shadow.offset.x.toPx(), shadow.offset.y.toPx()),
    )
    if (slices.reach == 0f) return { alpha -> drawRect(shadow.color, slices.shape.topLeft, slices.shape.size, alpha = alpha) }
    return slicedShadow(slices, shadow.color)
}

private fun slicedShadow(slices: ShadowSlices, color: Color): DrawScope.(alpha: Float) -> Unit {
    val shape = slices.shape
    val outer = slices.outer
    val core = slices.core
    val top = Brush.verticalGradient(
        *slices.edgeStops(color, from = outer.top, to = core.top, edgeAt = shape.top, inward = 1f),
        startY = outer.top,
        endY = core.top,
    )
    val bottom = Brush.verticalGradient(
        *slices.edgeStops(color, from = core.bottom, to = outer.bottom, edgeAt = shape.bottom, inward = -1f),
        startY = core.bottom,
        endY = outer.bottom,
    )
    val left = Brush.horizontalGradient(
        *slices.edgeStops(color, from = outer.left, to = core.left, edgeAt = shape.left, inward = 1f),
        startX = outer.left,
        endX = core.left,
    )
    val right = Brush.horizontalGradient(
        *slices.edgeStops(color, from = core.right, to = outer.right, edgeAt = shape.right, inward = -1f),
        startX = core.right,
        endX = outer.right,
    )
    val cornerRadius = slices.cornerDistance + slices.reach
    val cornerStops = stops(slices.sigma) { fraction -> slices.cornerDistance - fraction * cornerRadius }.tinted(color)
    val corner = { centre: Offset -> Brush.radialGradient(*cornerStops, center = centre, radius = cornerRadius) }
    val corners = listOf(
        Rect(outer.left, outer.top, core.left, core.top) to corner(core.topLeft),
        Rect(core.right, outer.top, outer.right, core.top) to corner(core.topRight),
        Rect(outer.left, core.bottom, core.left, outer.bottom) to corner(core.bottomLeft),
        Rect(core.right, core.bottom, outer.right, outer.bottom) to corner(core.bottomRight),
    )
    val edges = listOf(
        Rect(core.left, outer.top, core.right, core.top) to top,
        Rect(core.left, core.bottom, core.right, outer.bottom) to bottom,
        Rect(outer.left, core.top, core.left, core.bottom) to left,
        Rect(core.right, core.top, outer.right, core.bottom) to right,
    )
    val pieces = edges + corners
    return { alpha ->
        if (!core.isEmpty) drawRect(color, core.topLeft, core.size, alpha = alpha)
        pieces.forEach { (area, brush) ->
            if (!area.isEmpty) drawRect(brush, area.topLeft, area.size, alpha = alpha)
        }
    }
}

private fun ShadowSlices.edgeStops(color: Color, from: Float, to: Float, edgeAt: Float, inward: Float) =
    stops(sigma) { fraction -> inward * (from + (to - from) * fraction - edgeAt) }.tinted(color)

private fun stops(sigma: Float, distanceAt: (fraction: Float) -> Float): List<Pair<Float, Float>> =
    (0 until GRADIENT_STOPS).map { step ->
        val fraction = step / (GRADIENT_STOPS - 1f)
        fraction to edgeAlpha(distanceAt(fraction), sigma)
    }

private fun List<Pair<Float, Float>>.tinted(color: Color): Array<Pair<Float, Color>> =
    map { (fraction, alpha) -> fraction to color.copy(alpha = color.alpha * alpha) }.toTypedArray()

/** Draws [shadow] only outside the node's bounds, so gaps between see-through content show what is behind. */
fun Modifier.rectShadow(shadow: RectShadow): Modifier = drawWithCache {
    val painter = shadowPainter(shadow)
    onDrawWithContent {
        clipRect(clipOp = ClipOp.Difference) { painter() }
        drawContent()
    }
}
