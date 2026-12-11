package com.garulf.overwatch.ui.split

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

private const val SWEEP_MS = 2_000
private const val FADE_MS = 300
private const val SWEEP_END_ALPHA = 0.8f
private const val GRADIENT_ANGLE_DEG = 75.0
private const val GRADIENT_WIDTHS = 3f
private const val BAND_START_WIDTHS = -1.5f
private const val BAND_TRAVEL_WIDTHS = 3.6f
private val SHINE_FRAME = 1.5.dp
private val FadeEasing = CubicBezierEasing(0.16f, 0.86f, 0.43f, 0.99f)

/**
 * Steam's one-off focus shine: a light band slides once along a thin frame at the segment's edge,
 * then the frame fades out. Only draw state changes, so the animation never recomposes.
 */
@Composable
fun Modifier.focusShine(focused: Boolean, highlight: Color, skip: Boolean): Modifier {
    val travel = remember { Animatable(0f) }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(focused, skip) {
        alpha.snapTo(0f)
        if (!focused || skip) return@LaunchedEffect
        travel.snapTo(0f)
        alpha.snapTo(1f)
        coroutineScope {
            launch { travel.animateTo(1f, tween(SWEEP_MS, easing = LinearEasing)) }
            launch { alpha.animateTo(SWEEP_END_ALPHA, tween(SWEEP_MS, easing = LinearEasing)) }
        }
        alpha.animateTo(0f, tween(FADE_MS, easing = FadeEasing))
    }
    return drawWithCache {
        val frame = SHINE_FRAME.toPx()
        val band = shineBand(size, highlight)
        val start = BAND_START_WIDTHS * size.width
        val travelWidth = BAND_TRAVEL_WIDTHS * size.width
        val inset = Offset(frame / 2f, frame / 2f)
        val ring = Size(size.width - frame, size.height - frame)
        onDrawWithContent {
            drawContent()
            val opacity = alpha.value
            if (opacity <= 0f) return@onDrawWithContent
            val dx = start + travel.value * travelWidth
            translate(left = dx) {
                drawRect(band, topLeft = inset - Offset(dx, 0f), size = ring, alpha = opacity, style = Stroke(frame))
            }
        }
    }
}

/** The 75 degree highlight band, centred on x = 0, across a gradient three segments wide. */
private fun shineBand(size: Size, highlight: Color): Brush {
    val radians = Math.toRadians(GRADIENT_ANGLE_DEG)
    val direction = Offset(sin(radians).toFloat(), -cos(radians).toFloat())
    val length = GRADIENT_WIDTHS * size.width * direction.x + size.height * -direction.y
    val centre = Offset(0f, size.height / 2f)
    return Brush.linearGradient(
        0.33f to Color.Transparent,
        0.5f to highlight,
        0.66f to Color.Transparent,
        start = centre - direction * (length / 2f),
        end = centre + direction * (length / 2f),
    )
}
