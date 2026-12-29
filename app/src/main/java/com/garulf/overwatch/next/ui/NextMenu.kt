package com.garulf.overwatch.next.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextMotion
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent

private const val OPEN_FROM = 0.98f

/** A short list that opens beside the control that asked for it. It keeps focus until something is chosen or Back closes it. */
@Composable
internal fun <T> NextMenu(
    items: List<T>,
    label: (T) -> String,
    onChoose: (T) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    checked: (T) -> Boolean = { false },
) {
    val first = remember { FocusRequester() }
    val lowEffects = LocalLowEffects.current
    val open = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        first.requestFocusIfAttached()
        open.animateTo(1f, NextMotion.focus(lowEffects))
    }
    BackHandler(onBack = onDismiss)
    val start = items.indexOfFirst(checked).coerceAtLeast(0)
    Column(
        modifier
            .graphicsLayer {
                alpha = open.value
                val scale = OPEN_FROM + (1f - OPEN_FROM) * open.value
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            }
            .width(170.dp)
            .background(LocalNextTokens.current.seat, RoundedCornerShape(14.dp))
            .padding(8.dp)
            .verticalScroll(rememberScrollState())
            .focusGroup(),
    ) {
        items.forEachIndexed { index, item ->
            NextListRow(
                text = label(item),
                onClick = { onChoose(item) },
                checked = checked(item),
                modifier = Modifier
                    .then(if (index == start) Modifier.focusRequester(first) else Modifier)
                    .focusProperties {
                        left = FocusRequester.Cancel
                        right = FocusRequester.Cancel
                        if (index == 0) up = FocusRequester.Cancel
                        if (index == items.lastIndex) down = FocusRequester.Cancel
                    },
            )
        }
    }
}

@Composable
internal fun NextListRow(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, checked: Boolean = false) {
    val tokens = LocalNextTokens.current
    val accent = LocalAccent.current
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .onFocusChanged { focused = it.isFocused }
            .fillMaxWidth()
            .height(36.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (focused) tokens.line else Color.Transparent)
            .semantics { if (checked) selected = true }
            .clickable(interactionSource = null, indication = null, onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (focused) Box(Modifier.width(3.dp).fillMaxHeight().background(accent))
        BasicText(
            text,
            style = NextType.action.copy(color = if (focused) tokens.screen else tokens.dim),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 14.dp, end = if (checked) 34.dp else 14.dp),
        )
        if (checked) NextIcon(NextGlyph.CHECK, accent, Modifier.align(Alignment.CenterEnd).padding(end = 12.dp), size = 13.dp)
    }
}
