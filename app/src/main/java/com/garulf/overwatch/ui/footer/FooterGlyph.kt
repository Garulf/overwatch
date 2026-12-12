package com.garulf.overwatch.ui.footer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.theme.OverwatchColors

private val GlyphHeight = 18.75.dp

/** In dp, not sp: the glyph box is a fixed 18.75 dp, so a larger system font scale must not push "OK" out of it. */
private val OkTextHeight = 7.dp
private val HoldRingGap = 1.5.dp
private val HoldRingStroke = 1.dp
private val InkStroke = 1.5.dp
private val GlyphFill = OverwatchColors.Soft
private val GlyphInk = OverwatchColors.Deep

internal fun footerGlyphTag(button: FooterButton) = "footer-glyph:${button.name}"

/** The remote key a hint refers to, drawn as shapes so it does not depend on the font's arrow or mic glyphs. */
@Composable
fun FooterGlyph(button: FooterButton, modifier: Modifier = Modifier) {
    Box(
        modifier
            .testTag(footerGlyphTag(button))
            .size(GlyphHeight)
            .drawBehind {
                drawCircle(GlyphFill)
                when (button) {
                    FooterButton.HoldOk -> drawHoldRing()
                    FooterButton.Back -> drawBackArrow()
                    FooterButton.Search -> drawMicrophone()
                    FooterButton.Ok -> Unit
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (button == FooterButton.Ok || button == FooterButton.HoldOk) {
            val okSize = with(LocalDensity.current) { OkTextHeight.toSp() }
            Text("OK", color = GlyphInk, fontSize = okSize, lineHeight = okSize, fontWeight = FontWeight.Bold)
        }
    }
}

private fun DrawScope.drawHoldRing() {
    val stroke = HoldRingStroke.toPx()
    drawCircle(GlyphFill, radius = size.minDimension / 2 + HoldRingGap.toPx() + stroke / 2, style = Stroke(stroke))
}

private fun DrawScope.drawBackArrow() {
    val w = size.width
    val h = size.height
    val arrow = Path().apply {
        moveTo(w * 0.47f, h * 0.32f)
        lineTo(w * 0.29f, h * 0.5f)
        lineTo(w * 0.47f, h * 0.68f)
        moveTo(w * 0.29f, h * 0.5f)
        lineTo(w * 0.71f, h * 0.5f)
    }
    drawPath(arrow, GlyphInk, style = Stroke(InkStroke.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawMicrophone() {
    val w = size.width
    val h = size.height
    val stroke = InkStroke.toPx() * 0.8f
    val capsuleWidth = w * 0.22f
    drawRoundRect(
        GlyphInk,
        topLeft = Offset((w - capsuleWidth) / 2, h * 0.2f),
        size = Size(capsuleWidth, h * 0.38f),
        cornerRadius = CornerRadius(capsuleWidth / 2),
    )
    val cupWidth = w * 0.36f
    drawArc(
        GlyphInk,
        startAngle = 0f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset((w - cupWidth) / 2, h * 0.3f),
        size = Size(cupWidth, cupWidth),
        style = Stroke(stroke, cap = StrokeCap.Round),
    )
    drawLine(GlyphInk, Offset(w / 2, h * 0.3f + cupWidth), Offset(w / 2, h * 0.8f), stroke, StrokeCap.Round)
}
