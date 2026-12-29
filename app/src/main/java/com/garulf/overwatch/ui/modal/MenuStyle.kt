package com.garulf.overwatch.ui.modal

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.home.fill
import com.garulf.overwatch.home.stroke
import com.garulf.overwatch.next.ui.NextMenuDivider
import com.garulf.overwatch.next.ui.NextMenuRow
import com.garulf.overwatch.next.ui.NextMenuTitle
import com.garulf.overwatch.next.ui.nextPanel
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.RectShadow
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.launcherScreenSize
import com.garulf.overwatch.ui.rectShadow
import com.garulf.overwatch.ui.split.ChevronGlyph
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.SteamMenuEasing

internal val RowFocusFill = Color.White
internal val RowFocusText = OverwatchColors.Deep
private val RowCurrentFill = OverwatchColors.Segment

internal val MenuScrim = Color.Black.copy(alpha = 0.85f)
internal val MenuMinWidth = 210.dp
internal const val MENU_MAX_WIDTH_FRACTION = 0.7f
const val MENU_CHECK_TAG = "menu-check"

private val RowHeight = 36.dp
private val RowPadding = 10.5.dp
private val GroupGap = 1.5.dp
private val CheckSlot = 13.5.dp
private val CheckSize = 10.dp
private val LabelGap = 6.dp
private val TitleGap = 11.25.dp
private val CentreBottomMargin = 30.dp
private val ScreenTopMargin = 30.dp
private val StackedTitleHeight = TitleGap + 16.5.dp
private const val FADE_MS = 500
private val MenuShadow = RectShadow(Color.Black.copy(alpha = 0.5f), blurRadius = 6.dp)

enum class MenuCheck { NONE, UNCHECKED, CHECKED }
enum class MenuActionStyle { DEFAULT, PLAY, STOP, SUBMENU }

@Composable
fun rememberMenuFade(): Animatable<Float, AnimationVector1D> {
    val skip = LocalLowEffects.current
    val fade = remember { Animatable(if (skip) 1f else 0f) }
    LaunchedEffect(Unit) { fade.animateTo(1f, tween(FADE_MS, easing = SteamMenuEasing)) }
    return fade
}

fun Modifier.menuFade(fade: Animatable<Float, AnimationVector1D>): Modifier = graphicsLayer {
    alpha = fade.value
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

fun Modifier.menuPosition(): Modifier = padding(bottom = CentreBottomMargin)

/** Tallest a stacked menu's rows may be before they scroll, leaving room for the title and the screen margins. */
@Composable
fun Modifier.menuRowsMaxHeight(): Modifier {
    val screen = launcherScreenSize().height
    return heightIn(max = screen - CentreBottomMargin - StackedTitleHeight - ScreenTopMargin)
}

/** At least [MenuMinWidth], as wide as the widest row's content, at most [maxFraction] of the screen. */
@Composable
fun Modifier.menuWidth(maxFraction: Float = MENU_MAX_WIDTH_FRACTION): Modifier {
    val screen = launcherScreenSize().width
    return widthIn(min = MenuMinWidth, max = maxOf(MenuMinWidth, screen * maxFraction)).width(IntrinsicSize.Max)
}

/** The surface a menu's rows lie on. */
@Composable
fun Modifier.menuShadow(): Modifier =
    if (interfaceStyle() == InterfaceStyle.NEXT) nextPanel() else rectShadow(MenuShadow)

/** Keeps a child out of its parent's intrinsic width, so a long title wraps instead of widening the menu. */
fun Modifier.noIntrinsicWidth(): Modifier = this then NoIntrinsicWidthElement

private data object NoIntrinsicWidthElement : ModifierNodeElement<NoIntrinsicWidthNode>() {
    override fun create() = NoIntrinsicWidthNode()
    override fun update(node: NoIntrinsicWidthNode) = Unit
}

private class NoIntrinsicWidthNode : Modifier.Node(), LayoutModifierNode {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = 0

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = 0
}

@Composable
fun MenuTitle(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    if (interfaceStyle() == InterfaceStyle.NEXT) {
        NextMenuTitle(text, modifier.padding(bottom = TitleGap), maxLines)
        return
    }
    Text(
        text,
        color = OverwatchColors.MenuLabel,
        fontSize = 13.5.sp,
        lineHeight = 16.5.sp,
        textAlign = TextAlign.Center,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(bottom = TitleGap),
    )
}

@Composable
fun MenuGroupGap() {
    if (interfaceStyle() == InterfaceStyle.NEXT) {
        NextMenuDivider()
        return
    }
    Spacer(Modifier.fillMaxWidth().height(GroupGap).background(Color.Black))
}

@Composable
fun MenuRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    check: MenuCheck = MenuCheck.NONE,
    tag: String? = null,
    current: Boolean = false,
    style: MenuActionStyle = MenuActionStyle.DEFAULT,
    enabled: Boolean = true,
    onFocused: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val submenu = style == MenuActionStyle.SUBMENU
    val press = modifier
        .onFocusChanged {
            focused = it.isFocused
            if (it.isFocused) onFocused()
        }
        .onPreviewKeyEvent {
            if (!enabled || !submenu || it.key != Key.DirectionRight) return@onPreviewKeyEvent false
            if (it.type == KeyEventType.KeyDown) onClick()
            true
        }
        .clickable(interactionSource = null, indication = null, enabled = enabled, onClick = onClick)
        .then(if (check == MenuCheck.NONE) Modifier else Modifier.semantics { selected = check == MenuCheck.CHECKED })
    if (interfaceStyle() == InterfaceStyle.NEXT) {
        NextMenuRow(label, tag, focused, current, enabled, check, style, press)
        return
    }
    val highlighted = focused || (submenu && current)
    val icon = when (style) {
        MenuActionStyle.PLAY -> playIcon
        MenuActionStyle.STOP -> stopIcon
        else -> null
    }
    val textColor = when {
        focused && icon != null -> Color.White
        highlighted -> RowFocusText
        current -> Color.White
        icon != null -> OverwatchColors.MenuLabel
        else -> OverwatchColors.MenuIdle
    }
    val fill = when {
        focused && style == MenuActionStyle.PLAY -> OverwatchColors.Green
        focused && style == MenuActionStyle.STOP -> Color(0xFFDE3618)
        highlighted -> RowFocusFill
        current -> RowCurrentFill
        else -> OverwatchColors.MenuRaised
    }
    Row(
        press
            .fillMaxWidth()
            .height(RowHeight)
            .background(fill)
            .padding(start = RowPadding, end = if (submenu) 3.75.dp else RowPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LabelGap),
    ) {
        if (check != MenuCheck.NONE) CheckSlot(check == MenuCheck.CHECKED)
        if (icon != null) {
            Image(icon, contentDescription = null, modifier = Modifier.size(12.dp), colorFilter = ColorFilter.tint(textColor))
        }
        Text(
            label,
            color = textColor,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (submenu) Modifier.weight(1f) else Modifier,
        )
        if (tag != null) {
            Text(
                tag,
                color = if (focused) textColor else OverwatchColors.Muted,
                fontSize = 9.sp,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        if (submenu) ChevronGlyph(Color(0xFF9CA4A7), Modifier.size(10.5.dp).rotate(-90f))
    }
}

private val playIcon = ImageVector.Builder(
    defaultWidth = 12.dp, defaultHeight = 12.dp, viewportWidth = 16f, viewportHeight = 16f,
).apply {
    fill("M3 1L15 8L3 15Z", Color.White)
}.build()

private val stopIcon = ImageVector.Builder(
    defaultWidth = 12.dp, defaultHeight = 12.dp, viewportWidth = 16f, viewportHeight = 16f,
).apply {
    stroke("M2 2L14 14M2 14L14 2", Color.White, width = 2f)
}.build()

@Composable
private fun CheckSlot(checked: Boolean) {
    Box(Modifier.size(CheckSlot), contentAlignment = Alignment.Center) {
        if (checked) Image(checkIcon, contentDescription = null, modifier = Modifier.size(CheckSize).testTag(MENU_CHECK_TAG))
    }
}

private val checkIcon: ImageVector = ImageVector.Builder(
    defaultWidth = 10.dp, defaultHeight = 10.dp, viewportWidth = 10f, viewportHeight = 10f,
).apply {
    stroke("M1.2 5.3L3.9 8L8.8 2.2", OverwatchColors.Accent, width = 1.7f)
}.build()
