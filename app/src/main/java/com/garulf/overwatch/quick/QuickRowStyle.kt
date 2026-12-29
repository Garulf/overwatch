package com.garulf.overwatch.quick

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.next.settings.nextRowSurface
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.SettingsToggle
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.drawKnob
import com.garulf.overwatch.ui.focusFlash
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.sound.LocalUiSounds
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.LocalInk
import kotlin.math.roundToInt

internal val QuickInset = 12.dp
private val RowPadding = 7.5.dp
private val Separator = 0.75.dp
private val SeparatorColor = Color.White.copy(alpha = 0.1f)
private val RowFlash = Color.White.copy(alpha = 0.25f)
private val RowSettle = Color.White.copy(alpha = 0.15f)
private val HeaderColor = Color.White.copy(alpha = 0.7f)
internal val QuickRowText = 12.sp
private val QuickStatusText = 10.5.sp
private val SliderHeight = 18.dp
private val SliderKnob = 18.dp
private val SliderTrack = 4.5.dp
private const val SLIDER_RAIL_ALPHA = 0.15f

@Composable
internal fun QuickSection(header: String?, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
        if (header != null && interfaceStyle() == InterfaceStyle.NEXT) {
            BasicText(
                header,
                style = NextType.meta.copy(color = LocalNextTokens.current.dim),
                modifier = Modifier.padding(start = QuickInset, end = QuickInset, bottom = 6.dp),
            )
        } else if (header != null) {
            Text(
                header.uppercase(),
                color = HeaderColor,
                fontSize = 12.sp,
                lineHeight = 16.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.375.sp,
                modifier = Modifier.padding(start = QuickInset, end = QuickInset, bottom = 6.dp),
            )
        }
        content()
    }
}

@Composable
internal fun Modifier.quickRowFocus(
    focused: Boolean,
    open: Boolean = false,
    flash: Color = RowFlash,
    settle: Color = RowSettle,
    idle: Color = Color.Transparent,
): Modifier =
    if (interfaceStyle() == InterfaceStyle.NEXT) nextRowSurface(lit = focused || open, bar = focused)
    else focusFlash(focused, flash, settle, idle)

@Composable
internal fun QuickRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dimmed: Boolean = false,
    stateLabel: String? = null,
    trailing: @Composable () -> Unit = {},
) {
    QuickFocusRow(
        label = label,
        dimmed = dimmed,
        modifier = modifier,
        interaction = Modifier
            .semantics { stateLabel?.let { stateDescription = it } }
            .clickable(interactionSource = null, indication = null, onClick = onClick),
        trailing = { trailing() },
    )
}

@Composable
internal fun QuickToggleRow(
    label: String,
    on: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    locked: Boolean = false,
    onLocked: () -> Unit = {},
) {
    QuickFocusRow(
        label = label,
        dimmed = locked,
        modifier = modifier,
        interaction = Modifier
            .semantics { if (locked) stateDescription = OWNER_ONLY_STATE }
            .toggleable(
                value = on,
                interactionSource = null,
                indication = null,
                role = Role.Switch,
                onValueChange = { value -> if (locked) onLocked() else onToggle(value) },
            ),
    ) { focused -> SettingsToggle(on, rowFocused = focused) }
}

@Composable
internal fun QuickStatus(text: String) {
    Text(text, color = LocalInk.current.icon, fontSize = QuickStatusText, lineHeight = 15.sp, maxLines = 1)
}

@Composable
private fun QuickFocusRow(
    label: String,
    dimmed: Boolean,
    modifier: Modifier,
    interaction: Modifier,
    trailing: @Composable (Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val ink = LocalInk.current
    val idleLabel = if (dimmed) ink.idle else ink.label
    QuickRowFrame(
        separator = !focused,
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .quickRowFocus(focused)
            .then(interaction),
    ) {
        Text(
            label,
            color = if (focused) ink.text else idleLabel,
            fontSize = QuickRowText,
            lineHeight = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).padding(end = 6.dp),
        )
        trailing(focused)
    }
}

@Composable
internal fun QuickSliderRow(label: String, level: VolumeLevel, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val sounds = LocalUiSounds.current
    var focused by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(level) }
    LaunchedEffect(level) { shown = level }
    fun select(index: Int): Boolean {
        val next = shown.copy(index = index.coerceIn(0, shown.max))
        if (next == shown) return false
        shown = next
        onChange(next.index)
        return true
    }
    Column(
        modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .quickRowFocus(focused)
            .onPreviewKeyEvent { event ->
                val step = when (event.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    else -> return@onPreviewKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) {
                    val moved = select(shown.index + step)
                    sounds.navigated(moved, event.nativeKeyEvent.repeatCount > 0, event.nativeKeyEvent.eventTime)
                }
                true
            }
            .semantics {
                contentDescription = label
                stateDescription = "${shown.percent}%"
                progressBarRangeInfo = ProgressBarRangeInfo(
                    shown.index.toFloat(),
                    0f..shown.max.toFloat(),
                    (shown.max - 1).coerceAtLeast(0),
                )
                setProgress { target -> select(target.roundToInt()) }
            }
            .focusable()
            .padding(horizontal = QuickInset, vertical = RowPadding),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = if (focused) LocalInk.current.text else LocalInk.current.label, fontSize = QuickRowText, lineHeight = 15.sp)
            QuickStatus("${shown.percent}%")
        }
        val accent = LocalAccent.current
        val rail = LocalInk.current.text.copy(alpha = SLIDER_RAIL_ALPHA)
        val instant = LocalLowEffects.current
        val pop = remember { Animatable(1f) }
        LaunchedEffect(focused, instant) {
            if (focused && !instant) {
                pop.snapTo(1.4f)
                pop.animateTo(1f, tween(200, easing = LinearOutSlowInEasing))
            } else pop.snapTo(1f)
        }
        Canvas(Modifier.fillMaxWidth().padding(top = 6.dp).height(SliderHeight)) {
            val radius = SliderKnob.toPx() / 2
            val y = size.height / 2
            val start = radius
            val end = size.width - radius
            val fraction = if (shown.max == 0) 0f else shown.index.toFloat() / shown.max
            val thumb = Offset(start + (end - start) * fraction, y)
            val track = SliderTrack.toPx()
            drawLine(rail, Offset(start, y), Offset(end, y), track, StrokeCap.Round)
            drawLine(accent, Offset(start, y), thumb, track, StrokeCap.Round)
            if (focused) drawCircle(rail, (radius + 2.25.dp.toPx()) * pop.value, thumb)
            drawKnob(thumb, radius * pop.value, ring = false)
        }
    }
}

@Composable
internal fun QuickRowFrame(
    modifier: Modifier = Modifier,
    separator: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (separator && interfaceStyle() != InterfaceStyle.NEXT) Modifier.separatorBelow() else Modifier)
            .padding(horizontal = QuickInset, vertical = RowPadding),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

private fun Modifier.separatorBelow(): Modifier = drawBehind {
    val inset = QuickInset.toPx()
    val line = Separator.toPx()
    drawRect(SeparatorColor, topLeft = Offset(inset, size.height - line), size = Size(size.width - 2 * inset, line))
}
