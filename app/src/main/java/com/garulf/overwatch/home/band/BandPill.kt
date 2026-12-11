package com.garulf.overwatch.home.band

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.RecomposeProbe

const val BAND_COUNT_TAG = "band-pill-count"

val BAND_PILL_HEIGHT = 25.5.dp
private val PILL_PADDING = 12.dp
private val COUNT_GAP = 6.dp
private const val PILL_COLOR_MS = 100

private val PillShape = RoundedCornerShape(50)
private val UnselectedText = Color(0xFFDCDEDF)
private val SelectedFill = Color(0x26FFFFFF)
private val FocusedFill = Color.White
private val FocusedText = Color(0xFF23262E)
private val CountText = Color(0xFF8B929A)
private val FocusShadow = Shadow(radius = 4.5.dp, offset = DpOffset(0.dp, 2.25.dp), color = Color.Black.copy(alpha = 0.32f))

private class PillColors(val fill: Color, val text: Color, val count: Color)

private fun pillColors(selected: Boolean, focused: Boolean): PillColors = when {
    focused -> PillColors(FocusedFill, FocusedText, FocusedText)
    selected -> PillColors(SelectedFill, Color.White, CountText)
    else -> PillColors(Color.Transparent, UnselectedText, CountText)
}

/**
 * A Big Picture tab pill: bare text, a translucent fill when its tab is selected, and solid white
 * with a shadow while focused. [count] follows the label when it is above zero.
 */
@Composable
fun BandPill(
    label: String,
    selected: Boolean,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int = 0,
) {
    RecomposeProbe("pill")
    var focused by remember { mutableStateOf(false) }
    val target = pillColors(selected, focused)
    val spec = tween<Color>(PILL_COLOR_MS)
    val fill = animateColorAsState(target.fill, spec, label = "pillFill")
    val text by animateColorAsState(target.text, spec, label = "pillText")
    val countColor by animateColorAsState(target.count, spec, label = "pillCount")
    Row(
        modifier = modifier
            .semantics(mergeDescendants = true) { this.selected = selected }
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .focusable()
            .then(if (focused) Modifier.dropShadow(PillShape, FocusShadow) else Modifier)
            .drawBehind {
                val radius = size.height / 2
                drawRoundRect(fill.value, cornerRadius = CornerRadius(radius, radius))
            }
            .height(BAND_PILL_HEIGHT)
            .padding(horizontal = PILL_PADDING),
        horizontalArrangement = Arrangement.spacedBy(COUNT_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label.uppercase(), color = text, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.375.sp, maxLines = 1)
        if (count > 0) {
            Text(
                text = count.toString(),
                color = countColor,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.375.sp,
                maxLines = 1,
                modifier = Modifier.testTag(BAND_COUNT_TAG),
            )
        }
    }
}
