package com.garulf.overwatch.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

val FOCUS_OUTLINE_COLOR = Color(0xFFC7D0D9)
val FOCUS_OUTLINE_WIDTH = 1.5.dp
val FOCUS_OUTLINE_OUTSET = 2.dp
val ART_CORNER = 2.dp

private const val GLOW_ALPHA = 0.6f
private val GLOW_BLUR = 22.dp
private val GLOW_DROP = DpOffset(0.dp, 6.dp)

/**
 * The Steam-style focus mark: a thin light stroke outset from the art and, when [glow]
 * is visible, a soft tinted halo under the item. The halo is built from gradients
 * ([RectShadow]), so the focused item needs no blur, bitmap or offscreen layer.
 */
fun Modifier.focusOutline(focused: Boolean, glow: Color = Color.Transparent): Modifier =
    if (!focused) {
        this
    } else {
        this.drawWithCache {
            val strokeWidth = FOCUS_OUTLINE_WIDTH.toPx()
            val ring = outlineRect(size, FOCUS_OUTLINE_OUTSET.toPx(), strokeWidth)
            val corner = CornerRadius(ART_CORNER.toPx() + FOCUS_OUTLINE_OUTSET.toPx())
            val halo = if (glow.alpha > 0f) {
                shadowPainter(RectShadow(glow.copy(alpha = glow.alpha * GLOW_ALPHA), GLOW_BLUR, offset = GLOW_DROP))
            } else {
                null
            }
            onDrawWithContent {
                halo?.invoke(this)
                drawContent()
                drawRoundRect(
                    color = FOCUS_OUTLINE_COLOR,
                    topLeft = ring.topLeft,
                    size = ring.size,
                    cornerRadius = corner,
                    style = Stroke(strokeWidth),
                )
            }
        }
    }

/** The stroke's centre line, placed so its inner edge sits [outset] outside the item. */
internal fun outlineRect(size: Size, outset: Float, strokeWidth: Float): Rect =
    Rect(Offset.Zero, size).inflate(outset + strokeWidth / 2f)
