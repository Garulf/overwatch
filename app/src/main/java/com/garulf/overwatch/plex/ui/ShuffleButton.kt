package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.split.SPLIT_BUTTON_HEIGHT
import com.garulf.overwatch.ui.split.SPLIT_CORNER
import com.garulf.overwatch.ui.theme.OverwatchColors

const val SHUFFLE_TAG = "show-shuffle"

private val ShuffleFill = Color(0x24ACB2C9)

/** The show page's quick shuffle, sized to sit beside the play button. */
@Composable
fun ShuffleButton(busy: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val content = if (focused) OverwatchColors.Deep else Color.White
    Row(
        modifier
            .height(SPLIT_BUTTON_HEIGHT)
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) Color.White else ShuffleFill, RoundedCornerShape(SPLIT_CORNER))
            .clickable(interactionSource = null, indication = null, enabled = !busy, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "Shuffle" }
            .testTag(SHUFFLE_TAG)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(15.dp)) { shuffleGlyph(content) }
        Text(
            if (busy) "SHUFFLING…" else "SHUFFLE",
            color = content,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            maxLines = 1,
        )
    }
}

private fun DrawScope.shuffleGlyph(color: Color) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = w / 10f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val top = h * 0.28f
    val bottom = h * 0.72f
    val tip = w * 0.92f
    val head = w * 0.16f
    val crossing = Path().apply {
        moveTo(w * 0.08f, top)
        cubicTo(w * 0.45f, top, w * 0.45f, bottom, tip, bottom)
        moveTo(w * 0.08f, bottom)
        cubicTo(w * 0.45f, bottom, w * 0.45f, top, tip, top)
    }
    drawPath(crossing, color, style = stroke)
    for (y in listOf(top, bottom)) {
        drawLine(color, Offset(tip, y), Offset(tip - head, y - head), stroke.width, StrokeCap.Round)
        drawLine(color, Offset(tip, y), Offset(tip - head, y + head), stroke.width, StrokeCap.Round)
    }
}
