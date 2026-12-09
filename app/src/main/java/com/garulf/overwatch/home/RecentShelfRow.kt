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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.IntOffset
import coil3.ImageLoader
import com.garulf.overwatch.shelf.MediaShelfEntry
import com.garulf.overwatch.shelf.ShelfEntry
import com.garulf.overwatch.shelf.ShelfItem
import com.garulf.overwatch.ui.flatAlpha
import com.garulf.overwatch.ui.theme.FOCUS_MS
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.SnapEasing

private val STEP = CAPSULE_WIDTH + CAPSULE_GAP
private const val PASSED_FADE_MS = 200
private const val EMPTY_CAPSULE_KEY = "empty"

@Composable
fun RecentShelfRow(
    shelf: List<ShelfItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    selectedFocus: FocusRequester,
    upFocus: FocusRequester,
    tint: Color,
    imageLoader: ImageLoader,
    onLaunch: (ShelfItem) -> Unit,
    onOpenMenu: () -> Unit,
    onOpenApps: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focusedKey by remember { mutableStateOf<String?>(null) }
    val shift by animateDpAsState(
        targetValue = STEP * selectedIndex,
        animationSpec = tween(FOCUS_MS, easing = SnapEasing),
        label = "shelfShift",
    )

    fun keyAt(index: Int) = shelf.getOrNull(index)?.itemKey ?: EMPTY_CAPSULE_KEY
    val onFocusIndex: (Int) -> Unit = { index ->
        focusedKey = keyAt(index)
        onSelect(index)
    }
    val onBlurIndex: (Int) -> Unit = { index -> if (focusedKey == keyAt(index)) focusedKey = null }

    Row(
        modifier = modifier
            .wrapContentWidth(Alignment.Start, unbounded = true)
            .offset { IntOffset(-shift.roundToPx(), 0) },
        horizontalArrangement = Arrangement.spacedBy(CAPSULE_GAP),
    ) {
        if (shelf.isEmpty()) {
            EmptyCapsule(
                focused = focusedKey == EMPTY_CAPSULE_KEY,
                onClick = onOpenApps,
                modifier = rememberCapsuleFocus(0, selectedIndex, selectedFocus, upFocus, onFocusIndex, onBlurIndex, onOpenMenu),
            )
        }
        shelf.forEachIndexed { index, entry ->
            key(entry.itemKey) {
                val alpha by animateFloatAsState(
                    targetValue = if (index < selectedIndex) 0f else 1f,
                    animationSpec = tween(PASSED_FADE_MS),
                    label = "passedCapsule",
                )
                val capsuleModifier = Modifier
                    .flatAlpha { alpha }
                    .then(rememberCapsuleFocus(index, selectedIndex, selectedFocus, upFocus, onFocusIndex, onBlurIndex, onOpenMenu))
                val selected = index == selectedIndex
                val focused = entry.itemKey == focusedKey
                when (entry) {
                    is ShelfEntry -> AppCapsule(
                        app = entry.app,
                        selected = selected,
                        focused = focused,
                        tint = if (selected) tint else OverwatchColors.Pill,
                        imageLoader = imageLoader,
                        onClick = { onLaunch(entry) },
                        modifier = capsuleModifier,
                    )
                    is MediaShelfEntry -> MediaCapsule(
                        entry = entry,
                        selected = selected,
                        focused = focused,
                        imageLoader = imageLoader,
                        onClick = { onLaunch(entry) },
                        modifier = capsuleModifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberCapsuleFocus(
    index: Int,
    selectedIndex: Int,
    selectedFocus: FocusRequester,
    upFocus: FocusRequester,
    onFocusIndex: (Int) -> Unit,
    onBlurIndex: (Int) -> Unit,
    onOpenMenu: () -> Unit,
): Modifier {
    val focusIndex by rememberUpdatedState(onFocusIndex)
    val blurIndex by rememberUpdatedState(onBlurIndex)
    val openMenu by rememberUpdatedState(onOpenMenu)
    val isSelected = index == selectedIndex
    return remember(index, isSelected, selectedFocus, upFocus) {
        Modifier
            .then(if (isSelected) Modifier.focusRequester(selectedFocus) else Modifier)
            .focusProperties { up = upFocus }
            .onFocusChanged { state ->
                if (state.isFocused) focusIndex(index) else blurIndex(index)
            }
            .onPreviewKeyEvent { event ->
                val opensMenu = index == 0 && event.key == Key.DirectionLeft
                if (opensMenu && event.type == KeyEventType.KeyDown) openMenu()
                opensMenu
            }
    }
}
