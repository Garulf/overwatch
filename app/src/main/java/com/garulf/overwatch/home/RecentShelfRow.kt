package com.garulf.overwatch.home

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.IntOffset
import coil3.ImageLoader
import com.garulf.overwatch.shelf.ShelfEntry
import com.garulf.overwatch.ui.theme.FOCUS_MS
import com.garulf.overwatch.ui.theme.SnapEasing

private val STEP = CAPSULE_WIDTH + CAPSULE_GAP
private const val PASSED_FADE_MS = 200
private const val NO_CAPSULE = -1

@Composable
fun RecentShelfRow(
    shelf: List<ShelfEntry>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    selectedFocus: FocusRequester,
    upFocus: FocusRequester,
    tint: Color,
    imageLoader: ImageLoader,
    onLaunch: (ShelfEntry) -> Unit,
    onOpenMenu: () -> Unit,
    onOpenApps: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focusedIndex by remember { mutableIntStateOf(NO_CAPSULE) }
    val shift by animateDpAsState(
        targetValue = STEP * selectedIndex,
        animationSpec = tween(FOCUS_MS, easing = SnapEasing),
        label = "shelfShift",
    )

    fun Modifier.capsuleFocus(index: Int): Modifier = this
        .then(if (index == selectedIndex) Modifier.focusRequester(selectedFocus) else Modifier)
        .focusProperties { up = upFocus }
        .onFocusChanged { state ->
            if (state.isFocused) {
                focusedIndex = index
                onSelect(index)
            } else if (focusedIndex == index) {
                focusedIndex = NO_CAPSULE
            }
        }
        .onPreviewKeyEvent { event ->
            val opensMenu = index == 0 && event.key == Key.DirectionLeft
            if (opensMenu && event.type == KeyEventType.KeyDown) onOpenMenu()
            opensMenu
        }

    Row(
        modifier = modifier
            .wrapContentWidth(Alignment.Start, unbounded = true)
            .offset { IntOffset(-shift.roundToPx(), 0) },
        horizontalArrangement = Arrangement.spacedBy(CAPSULE_GAP),
    ) {
        if (shelf.isEmpty()) {
            EmptyCapsule(
                focused = focusedIndex == 0,
                onClick = onOpenApps,
                modifier = Modifier.capsuleFocus(0),
            )
        }
        shelf.forEachIndexed { index, entry ->
            val alpha by animateFloatAsState(
                targetValue = if (index < selectedIndex) 0f else 1f,
                animationSpec = tween(PASSED_FADE_MS),
                label = "passedCapsule",
            )
            AppCapsule(
                app = entry.app,
                selected = index == selectedIndex,
                focused = index == focusedIndex,
                tint = tint,
                imageLoader = imageLoader,
                onClick = { onLaunch(entry) },
                modifier = Modifier.graphicsLayer { this.alpha = alpha }.capsuleFocus(index),
            )
        }
    }
}
