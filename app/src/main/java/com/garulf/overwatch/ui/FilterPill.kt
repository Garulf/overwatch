package com.garulf.overwatch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.theme.OverwatchColors

private val PillShape = RoundedCornerShape(50)
private const val UNSELECTED_TEXT_ALPHA = 0.8f

/** Fill and text colours of one pill: selected is dark grey, focused is light, otherwise bare muted text. */
fun pillColors(selected: Boolean, focused: Boolean): Pair<Color, Color> = when {
    focused -> OverwatchColors.Soft to OverwatchColors.Background
    selected -> OverwatchColors.Segment to Color.White
    else -> Color.Transparent to OverwatchColors.Soft.copy(alpha = UNSELECTED_TEXT_ALPHA)
}

/**
 * The one filter pill: uppercase, letter-spaced, with an optional muted [count] after the label.
 * Focus is shown by the fill changing, because the shared outline's corner would clash with a
 * round pill. [onLeft] lets the first pill of a row hand Left to the side menu.
 */
@Composable
fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int? = null,
    onLeft: (() -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val (fill, text) = pillColors(selected, focused)
    Row(
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                val opensMenu = onLeft != null && event.key == Key.DirectionLeft
                if (opensMenu && event.type == KeyEventType.KeyDown) onLeft()
                opensMenu
            }
            .background(fill, PillShape)
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label.uppercase(), color = text, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, maxLines = 1)
        count?.let {
            Text(
                text = it.toString(),
                color = if (focused) OverwatchColors.Background.copy(alpha = 0.6f) else OverwatchColors.Muted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                maxLines = 1,
            )
        }
    }
}
