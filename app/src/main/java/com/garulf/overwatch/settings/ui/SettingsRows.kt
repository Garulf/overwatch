package com.garulf.overwatch.settings.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.home.stroke
import com.garulf.overwatch.next.settings.NextSectionHeader
import com.garulf.overwatch.next.settings.NextSettingChoice
import com.garulf.overwatch.next.settings.NextSettingLayout
import com.garulf.overwatch.next.settings.NextSettingValue
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.RectShadow
import com.garulf.overwatch.ui.rectShadow
import com.garulf.overwatch.ui.SettingsToggle
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.settingsRowCard
import com.garulf.overwatch.ui.sound.LocalUiSounds
import com.garulf.overwatch.ui.sound.toggleSound
import com.garulf.overwatch.ui.theme.OverwatchColors

private val RowPadding = 9.dp
private val RowGap = 4.5.dp
private val RowContentGap = 9.dp
private val LabelOnlyHeight = 33.dp
private val DescriptionGap = 3.dp
private val SectionGap = 14.dp
private val DropDownHeight = 30.dp
private val DropDownMinWidth = 187.5.dp
private val DropDownPadding = 12.dp
private val DropDownChevronGap = 6.dp
private val ChevronSize = 12.dp
private val DropDownFill = Color.White.copy(alpha = 0.15f)
private val DropDownShadow = RectShadow(Color.Black.copy(alpha = 0.25f), blurRadius = 3.dp, offset = DpOffset(0.dp, 3.dp))
private val DropDownShape = RoundedCornerShape(1.5.dp)
private const val DISABLED_ALPHA = 0.4f

internal fun Modifier.scrollIndicator(scroll: ScrollState, endInset: Dp) = drawWithContent {
    drawContent()
    if (scroll.maxValue <= 0) return@drawWithContent
    val scale = size.height / (size.height + scroll.maxValue)
    val x = size.width - endInset.toPx()
    val top = scroll.value * scale
    drawLine(OverwatchColors.MenuIcon, Offset(x, top), Offset(x, top + size.height * scale), strokeWidth = 2.dp.toPx())
}

@Composable
internal fun SectionHeader(text: String, first: Boolean = false) {
    if (interfaceStyle() == InterfaceStyle.NEXT) return NextSectionHeader(text, first)
    Row(
        Modifier.fillMaxWidth().padding(top = if (first) 0.dp else SectionGap, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text,
            color = OverwatchColors.MenuLabel,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() },
        )
        Box(Modifier.weight(1f).height(1.dp).background(OverwatchColors.Segment))
    }
}

@Composable
internal fun InfoRow(
    title: String,
    subtitle: String? = null,
    value: String? = null,
    anchor: String = title,
    modifier: Modifier = Modifier,
) {
    val focus = LocalSettingFocus.current
    if (focus != null && (focus.title == anchor || focus.fallback == anchor)) {
        val interaction = Modifier.semantics(mergeDescendants = true) {}.focusable()
        InteractiveRow(title, subtitle, modifier, interaction, anchor = anchor) { focused ->
            if (value != null) ValueText(value, focused)
        }
    } else {
        RowLayout(modifier.padding(top = RowGap), title, subtitle, focused = false) {
            if (value != null) ValueText(value, focused = false)
        }
    }
}

@Composable
internal fun SettingRow(
    title: String,
    subtitle: String? = null,
    value: String? = null,
    leading: @Composable () -> Unit = {},
    trailing: @Composable (focused: Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    anchor: String? = title,
    onClick: () -> Unit,
) {
    val press = if (onLongClick == null) {
        Modifier.clickable(interactionSource = null, indication = null, onClick = onClick)
    } else {
        Modifier.combinedClickable(interactionSource = null, indication = null, onClick = onClick, onLongClick = onLongClick)
    }
    InteractiveRow(title, subtitle, modifier, press, leading, anchor) { focused ->
        if (value != null) ValueText(value, focused)
        trailing(focused)
    }
}

@Composable
private fun InteractiveRow(
    title: String,
    subtitle: String?,
    modifier: Modifier,
    interaction: Modifier,
    leading: @Composable () -> Unit = {},
    anchor: String? = title,
    trailing: @Composable (focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    RowLayout(
        modifier = modifier
            .settingAnchor(anchor)
            .padding(top = RowGap)
            .onFocusChanged { focused = it.isFocused }
            .settingsRowCard(focused)
            .then(interaction),
        title = title,
        subtitle = subtitle,
        focused = focused,
        leading = leading,
    ) {
        trailing(focused)
    }
}

@Composable
internal fun ToggleRow(
    title: String,
    subtitle: String? = null,
    on: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onToggle: (Boolean) -> Unit,
) {
    val sounds = LocalUiSounds.current
    InteractiveRow(
        title = title,
        subtitle = subtitle,
        modifier = if (enabled) modifier else modifier.alpha(DISABLED_ALPHA),
        interaction = Modifier.toggleable(
            value = on,
            enabled = enabled,
            role = Role.Switch,
            interactionSource = null,
            indication = null,
        ) { next ->
            if (enabled) {
                sounds.play(toggleSound(next))
                onToggle(next)
            }
        },
        trailing = { focused -> SettingsToggle(on, focused) },
    )
}

@Composable
private fun RowLayout(
    modifier: Modifier,
    title: String,
    subtitle: String?,
    focused: Boolean,
    leading: @Composable () -> Unit = {},
    end: @Composable RowScope.() -> Unit,
) {
    if (interfaceStyle() == InterfaceStyle.NEXT) return NextSettingLayout(title, subtitle, focused, modifier, leading, end)
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = LabelOnlyHeight).padding(RowPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RowContentGap),
    ) {
        leading()
        Column(Modifier.weight(1f)) {
            Text(title, color = if (focused) Color.White else OverwatchColors.MenuLabel, fontSize = 12.sp, lineHeight = 15.sp)
            if (subtitle != null) {
                Text(
                    subtitle,
                    color = if (focused) OverwatchColors.MenuLabel else OverwatchColors.MenuIdle,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    modifier = Modifier.padding(top = DescriptionGap),
                )
            }
        }
        end()
    }
}

@Composable
private fun ValueText(value: String, focused: Boolean) {
    if (interfaceStyle() == InterfaceStyle.NEXT) return NextSettingValue(value, focused)
    Text(value, color = if (focused) OverwatchColors.MenuLabel else OverwatchColors.MenuIdle, fontSize = 12.sp, lineHeight = 15.sp)
}

/** The row owns focus, so the button follows [rowFocused]. */
@Composable
internal fun DropDownButton(label: String, rowFocused: Boolean, leading: @Composable () -> Unit = {}) {
    if (interfaceStyle() == InterfaceStyle.NEXT) return NextSettingChoice(label, rowFocused, leading)
    val textColor = if (rowFocused) OverwatchColors.MenuRaised else OverwatchColors.MenuLabel
    Box(
        Modifier
            .then(if (rowFocused) Modifier.rectShadow(DropDownShadow) else Modifier)
            .background(if (rowFocused) Color.White else DropDownFill, DropDownShape)
            .height(DropDownHeight)
            .widthIn(min = DropDownMinWidth)
            .padding(horizontal = DropDownPadding),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier.padding(end = ChevronSize + DropDownChevronGap),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DropDownChevronGap),
        ) {
            leading()
            Text(label, color = textColor, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Image(
            chevronDown,
            contentDescription = null,
            colorFilter = ColorFilter.tint(textColor),
            modifier = Modifier.align(Alignment.CenterEnd).size(ChevronSize),
        )
    }
}

private val chevronDown: ImageVector = ImageVector.Builder(
    defaultWidth = 12.dp, defaultHeight = 12.dp, viewportWidth = 12f, viewportHeight = 12f,
).apply {
    stroke("M2.5 4.5L6 8l3.5-3.5", OverwatchColors.Text, width = 1.5f)
}.build()
