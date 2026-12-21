package com.garulf.overwatch.shell

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import com.garulf.overwatch.home.band.LocalLayout
import com.garulf.overwatch.ui.LocalLowEffects
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.footer.FOOTER_HEIGHT
import com.garulf.overwatch.ui.footer.FooterButton
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.MENU_TOP_INSET
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.ui.focusFlash
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.SteamFocusEasing
import com.garulf.overwatch.update.ui.UpdateBadgeIcon

val SIDE_MENU_WIDTH = 180.dp
private val RowHeight = 36.dp
private val IconSize = 15.dp
private const val RAISED_SCALE = 1.1f
private const val SCALE_MS = 320
private val RaisedOrigin = TransformOrigin(0.12f, 0.5f)
private val BarWidth = 7.5.dp
private val BarHeight = 18.dp
private val BarStart = (-2.25).dp
private val BarRadius = 4.5.dp
private val BottomShadow = 7.5.dp
private val BottomShadowColor = Color.Black.copy(alpha = 0.25f)

@Composable
fun SideMenu(
    current: MenuItem,
    onChoose: (MenuItem) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    settingsBadge: Boolean = false,
    onNight: ((MenuItem) -> Unit)? = null,
    movieNight: Boolean = false,
    active: Boolean = true,
    preview: @Composable (MenuItem) -> Unit = {},
) {
    val initialFocus = remember { FocusRequester() }
    val layout = LocalLayout.current
    val items = layout.visible
    val initial = current.takeIf { it in items } ?: MenuItem.HOME
    var highlighted by remember { mutableStateOf(initial) }
    var settled by remember { mutableStateOf<MenuItem?>(null) }
    val show = active && layout.previews && !LocalLowEffects.current
    LaunchedEffect(active, initial) { if (active) initialFocus.requestFocusIfAttached() }
    LaunchedEffect(highlighted, show) {
        settled = null
        if (show) {
            kotlinx.coroutines.delay(420)
            settled = highlighted
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(
            modifier = modifier
                .padding(top = MENU_TOP_INSET, bottom = FOOTER_HEIGHT)
                .width(SIDE_MENU_WIDTH)
                .fillMaxHeight()
                .background(OverwatchColors.Deep)
                .clipToBounds()
                .drawWithContent {
                    drawContent()
                    drawShadowAboveFooter()
                }
                .onPreviewKeyEvent { event ->
                    val isRight = event.key == Key.DirectionRight
                    if (isRight && event.type == KeyEventType.KeyDown) onClose()
                    isRight
                },
            verticalArrangement = Arrangement.Center,
        ) {
            items.forEach { item ->
                MenuRow(
                    item = item,
                    current = item == current,
                    badged = settingsBadge && item == MenuItem.SETTINGS,
                    modifier = Modifier
                        .focusProperties { canFocus = active }
                        .onFocusChanged { if (it.isFocused) highlighted = item }
                        .then(if (item == initial) Modifier.focusRequester(initialFocus) else Modifier)
                        .then(if (item == items.first()) Modifier.focusProperties { up = FocusRequester.Cancel } else Modifier)
                        .then(if (item == items.last()) Modifier.focusProperties { down = FocusRequester.Cancel } else Modifier),
                    action = Modifier.menuAction(item, movieNight, onChoose, onNight),
                )
            }
        }
        if (show) settled?.let { item ->
            Box(Modifier.padding(start = 24.dp)) { preview(item) }
        }
    }
}

private fun Modifier.menuAction(
    item: MenuItem,
    movieNight: Boolean,
    onChoose: (MenuItem) -> Unit,
    onNight: ((MenuItem) -> Unit)?,
): Modifier {
    val label = when (item) {
        MenuItem.MOVIES -> if (movieNight) "End movie night" else "Movie night"
        MenuItem.GAMES -> "Game night"
        else -> null
    }
    if (label == null || onNight == null) {
        return clickable(interactionSource = null, indication = null) { onChoose(item) }
    }
    return footerHints(FooterHint(FooterButton.HoldOk, label))
        .combinedClickable(
            interactionSource = null,
            indication = null,
            onClick = { onChoose(item) },
            onLongClickLabel = label,
            onLongClick = { onNight(item) },
        )
}

private fun DrawScope.drawShadowAboveFooter() {
    val height = BottomShadow.toPx()
    drawRect(
        Brush.verticalGradient(listOf(Color.Transparent, BottomShadowColor), startY = size.height - height, endY = size.height),
        topLeft = Offset(0f, size.height - height),
        size = Size(size.width, height),
    )
}

internal data class MenuRowLook(
    val raised: Boolean,
    val bar: Boolean,
    val content: Color,
    val flash: Color,
    val settle: Color,
)

private val White = Color.White

internal fun menuRowLook(focused: Boolean, current: Boolean): MenuRowLook = when {
    focused && current -> MenuRowLook(raised = true, bar = true, White, White.copy(alpha = 0.5f), White.copy(alpha = 0.2f))
    focused -> MenuRowLook(raised = true, bar = false, White, White.copy(alpha = 0.3f), White.copy(alpha = 0.1f))
    current -> MenuRowLook(raised = true, bar = true, White, Color.Transparent, Color.Transparent)
    else -> MenuRowLook(raised = false, bar = false, OverwatchColors.MenuIdle, Color.Transparent, Color.Transparent)
}

@Composable
private fun MenuRow(item: MenuItem, current: Boolean, badged: Boolean, modifier: Modifier, action: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val look = menuRowLook(focused, current)
    val scale by animateFloatAsState(
        targetValue = if (look.raised) RAISED_SCALE else 1f,
        animationSpec = tween(SCALE_MS, easing = SteamFocusEasing),
        label = "menuRowScale",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(RowHeight)
            .onFocusChanged { focused = it.isFocused }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                transformOrigin = RaisedOrigin
            }
            .focusFlash(focused, look.flash, look.settle)
            .then(if (look.bar) Modifier.currentPageBar() else Modifier)
            .then(action)
            .padding(start = 18.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MenuIcon(item, badged, look.content)
        Spacer(Modifier.width(12.dp))
        Text(text = item.label, color = look.content, fontSize = 13.5.sp, maxLines = 1)
    }
}

@Composable
private fun MenuIcon(item: MenuItem, badged: Boolean, tint: Color) {
    val size = Modifier.size(IconSize)
    if (badged) UpdateBadgeIcon(tint, size) else Image(item.icon, contentDescription = null, modifier = size, colorFilter = ColorFilter.tint(tint))
}

private fun Modifier.currentPageBar(): Modifier = drawBehind {
    val bar = Size(BarWidth.toPx(), BarHeight.toPx())
    drawRoundRect(
        color = OverwatchColors.Accent,
        topLeft = Offset(BarStart.toPx(), (size.height - bar.height) / 2f),
        size = bar,
        cornerRadius = CornerRadius(BarRadius.toPx()),
    )
}
