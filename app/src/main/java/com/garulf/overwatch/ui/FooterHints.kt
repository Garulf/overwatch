package com.garulf.overwatch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.theme.OverwatchColors

val FOOTER_HEIGHT = 30.dp
val MENU_TOP_INSET = 30.dp
const val FOOTER_TAG = "footer"

private val FooterFill = Color.Black.copy(alpha = 0.5f)
private val HairlineColor = Color.White.copy(alpha = 0.05f)
private val Hairline = 0.75.dp
private val GlyphHeight = 18.75.dp

data class FooterHint(val glyph: String, val label: String?)

val SelectHint = FooterHint("OK", "Select")
val BackHint = FooterHint("\u2190", "Back")

@Composable
fun FooterHints(hints: List<FooterHint>, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .testTag(FOOTER_TAG)
            .fillMaxWidth()
            .height(FOOTER_HEIGHT)
            .background(FooterFill)
            .drawBehind { drawHairline() }
            .padding(horizontal = 16.4.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        hints.forEach { Hint(it) }
    }
}

private fun DrawScope.drawHairline() {
    val brush = Brush.horizontalGradient(
        0f to Color.Transparent,
        0.25f to HairlineColor,
        0.75f to HairlineColor,
        1f to Color.Transparent,
    )
    drawRect(brush, size = Size(size.width, Hairline.toPx()))
}

@Composable
private fun Hint(hint: FooterHint) {
    Row(
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.75.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .height(GlyphHeight)
                .widthIn(min = GlyphHeight)
                .background(OverwatchColors.Soft, CircleShape)
                .padding(horizontal = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(hint.glyph, color = Color.Black, fontSize = 8.sp, fontWeight = FontWeight.Bold)
        }
        if (hint.label != null) {
            Text(
                hint.label.uppercase(),
                color = Color.White,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.375.sp,
            )
        }
    }
}
