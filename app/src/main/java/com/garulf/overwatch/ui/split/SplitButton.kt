package com.garulf.overwatch.ui.split

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.zIndex
import com.garulf.overwatch.ui.focusOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.theme.OverwatchColors

val SPLIT_BUTTON_HEIGHT = 45.dp
val SPLIT_MAIN_WIDTH = 200.dp
private val SEGMENT_CORNER = 2.dp

fun toneColor(tone: SplitTone): Color = when (tone) {
    SplitTone.PLAY -> OverwatchColors.Green
    SplitTone.RESUME -> OverwatchColors.Accent
    SplitTone.NEUTRAL -> OverwatchColors.Segment
}

const val SPLIT_MAIN_TAG = "split-main"
const val SPLIT_CHEVRON_TAG = "split-chevron"

@Composable
fun <P, A> SplitButton(
    ui: SplitButtonUi<P, A>,
    onPlay: () -> Unit,
    modals: SplitModalState,
    modifier: Modifier = Modifier,
) {
    Row(modifier.height(SPLIT_BUTTON_HEIGHT).focusGroup()) {
        val hasChoices = ui.hasChoices()
        MainSegment(ui.label, toneColor(ui.tone), modals.mainFocus, hasChoices, if (ui.enabled) onPlay else ({}))
        if (hasChoices) ChevronSegment(modals.chevronFocus) { modals.open(SplitModal.CHOICES) }
    }
}

@Composable
private fun MainSegment(label: String, color: Color, focusRequester: FocusRequester, hasChevron: Boolean, onPlay: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = if (hasChevron) {
        RoundedCornerShape(topStart = SEGMENT_CORNER, bottomStart = SEGMENT_CORNER)
    } else {
        RoundedCornerShape(SEGMENT_CORNER)
    }
    Row(
        Modifier
            .width(SPLIT_MAIN_WIDTH)
            .fillMaxHeight()
            .zIndex(if (focused) 1f else 0f)
            .focusRequester(focusRequester)
            .onFocusChanged { focused = it.isFocused }
            .focusOutline(focused)
            .background(color, shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onPlay)
            .padding(start = 18.dp)
            .testTag(SPLIT_MAIN_TAG),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayGlyph(Modifier.size(width = 16.dp, height = 18.dp))
        Text(label, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.padding(start = 18.dp))
    }
}

@Composable
private fun PlayGlyph(modifier: Modifier) {
    Canvas(modifier) {
        val triangle = Path().apply {
            moveTo(0f, 0f)
            lineTo(size.width, size.height / 2f)
            lineTo(0f, size.height)
            close()
        }
        drawPath(triangle, Color.White)
    }
}

@Composable
private fun ChevronSegment(focusRequester: FocusRequester, onOpen: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(topEnd = SEGMENT_CORNER, bottomEnd = SEGMENT_CORNER)
    Box(
        Modifier
            .width(SPLIT_BUTTON_HEIGHT)
            .fillMaxHeight()
            .zIndex(if (focused) 1f else 0f)
            .focusRequester(focusRequester)
            .onFocusChanged { focused = it.isFocused }
            .focusOutline(focused)
            .background(OverwatchColors.Segment, shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOpen)
            .testTag(SPLIT_CHEVRON_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(width = 16.dp, height = 10.dp)) {
            val stroke = 2.5.dp.toPx()
            val chevron = Path().apply {
                moveTo(stroke / 2f, stroke / 2f)
                lineTo(size.width / 2f, size.height - stroke / 2f)
                lineTo(size.width - stroke / 2f, stroke / 2f)
            }
            drawPath(chevron, Color.White, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
