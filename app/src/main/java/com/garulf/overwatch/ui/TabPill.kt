package com.garulf.overwatch.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.sound.LocalUiSounds
import com.garulf.overwatch.ui.sound.UiSound
import com.garulf.overwatch.ui.theme.OverwatchColors

const val TAB_PILL_COUNT_TAG = "tab-pill-count"

val TAB_PILL_HEIGHT = 25.5.dp
val TAB_PILL_GAP = 1.5.dp
private val TAB_PILL_PADDING = 10.dp
private val TAB_COUNT_GAP = 6.dp
private const val TAB_PILL_COLOR_MS = 100

private val TabPillShape = RoundedCornerShape(50)
private val TabSelectedFill = Color(0x38FFFFFF)
private val TabFocusedFill = Color.White
private val TabFocusShadow = Shadow(radius = 4.5.dp, offset = DpOffset(0.dp, 2.25.dp), color = Color.Black.copy(alpha = 0.32f))

private class TabPillColors(val fill: Color, val text: Color, val count: Color)

private fun tabPillColors(selected: Boolean, focused: Boolean): TabPillColors = when {
    focused -> TabPillColors(TabFocusedFill, OverwatchColors.MenuRaised, OverwatchColors.MenuRaised)
    selected -> TabPillColors(TabSelectedFill, Color.White, OverwatchColors.Soft)
    else -> TabPillColors(Color.Transparent, OverwatchColors.MenuLabel, OverwatchColors.MenuIdle)
}

/**
 * A Big Picture tab pill: bare text, a translucent fill when its tab is selected, and solid white
 * with a shadow while focused. [count] follows the label when it is above zero. [onFocused] selects
 * a tab while browsing. [onClick] can then enter its content or select a press-only pill.
 */
@Composable
fun TabPill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onFocused: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    count: Int = 0,
) {
    RecomposeProbe("pill")
    val sounds = LocalUiSounds.current
    var focused by remember { mutableStateOf(false) }
    val target = tabPillColors(selected, focused)
    val spec = tween<Color>(TAB_PILL_COLOR_MS)
    val fill = animateColorAsState(target.fill, spec, label = "pillFill")
    val text by animateColorAsState(target.text, spec, label = "pillText")
    val countColor by animateColorAsState(target.count, spec, label = "pillCount")
    Row(
        modifier = modifier
            .semantics(mergeDescendants = true) { this.selected = selected }
            .onFocusChanged {
                val gained = it.isFocused && !focused
                focused = it.isFocused
                if (gained && onFocused != null && !selected) sounds.play(UiSound.CHANGE_TABS)
                if (gained) onFocused?.invoke()
            }
            .then(
                if (onClick != null) {
                    Modifier.clickable(interactionSource = null, indication = null) {
                        if (!selected && onFocused == null) sounds.play(UiSound.CHANGE_TABS)
                        onClick()
                    }
                } else {
                    Modifier.focusable()
                },
            )
            .then(if (focused) Modifier.dropShadow(TabPillShape, TabFocusShadow) else Modifier)
            .drawBehind {
                val radius = size.height / 2
                drawRoundRect(fill.value, cornerRadius = CornerRadius(radius, radius))
            }
            .height(TAB_PILL_HEIGHT)
            .padding(horizontal = TAB_PILL_PADDING),
        horizontalArrangement = Arrangement.spacedBy(TAB_COUNT_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label.uppercase(),
            color = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.375.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (count > 0) {
            Text(
                text = count.toString(),
                color = countColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.375.sp,
                maxLines = 1,
                modifier = Modifier.testTag(TAB_PILL_COUNT_TAG),
            )
        }
    }
}
