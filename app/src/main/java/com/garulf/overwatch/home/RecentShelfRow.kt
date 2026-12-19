package com.garulf.overwatch.home

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.IntOffset
import coil3.ImageLoader
import com.garulf.overwatch.shelf.GameShelfEntry
import com.garulf.overwatch.shelf.MediaShelfEntry
import com.garulf.overwatch.shelf.ResumeShelfEntry
import com.garulf.overwatch.shelf.ShelfEntry
import com.garulf.overwatch.shelf.ShelfItem
import com.garulf.overwatch.shelf.VideoShelfEntry
import com.garulf.overwatch.ui.RecomposeProbe
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.SnapEasing

private const val EMPTY_CAPSULE_KEY = "empty"
private val dividerBrush = Brush.verticalGradient(listOf(Color.Transparent, Color(0xEEBBBBBB), Color.Transparent))

@Composable
fun RecentShelfRow(
    shelf: List<ShelfItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    selectedFocus: FocusRequester,
    upFocus: FocusRequester,
    downFocus: () -> FocusRequester,
    tint: Color,
    imageLoader: ImageLoader,
    hostId: String?,
    onLaunch: (ShelfItem) -> Unit,
    onOpenMenu: () -> Unit,
    onOpenApps: () -> Unit,
    preferences: RecentPreferences = RecentPreferences(),
    onOptions: (ShelfItem) -> Unit = {},
    onRemove: (ShelfItem) -> Unit = {},
    modifier: Modifier = Modifier,
    layout: ShelfLayout = HomeShelf,
) {
    RecomposeProbe("shelf")
    var focusedKey by remember { mutableStateOf<String?>(null) }
    val scroll by animateDpAsState(
        targetValue = layout.scroll(selectedIndex, shelf.size),
        animationSpec = tween(if (LocalLowEffects.current) 0 else 120, easing = SnapEasing),
        label = "shelfScroll",
    )

    fun keyAt(index: Int) = shelf.getOrNull(index)?.itemKey ?: EMPTY_CAPSULE_KEY
    val onFocusIndex: (Int) -> Unit = { index ->
        focusedKey = keyAt(index)
        onSelect(index)
    }
    val onBlurIndex: (Int) -> Unit = { index -> if (focusedKey == keyAt(index)) focusedKey = null }

    Row(
        modifier = modifier
            .semantics { testTagsAsResourceId = true }
            .wrapContentWidth(Alignment.Start, unbounded = true)
            .offset { IntOffset(-scroll.roundToPx(), 0) },
        horizontalArrangement = Arrangement.spacedBy(layout.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (shelf.isEmpty()) {
            EmptyCapsule(
                style = CapsuleStyle(layout.heroWidth, layout.height, hero = true, focused = focusedKey == EMPTY_CAPSULE_KEY, tint = OverwatchColors.Pill),
                onClick = onOpenApps,
                modifier = rememberCapsuleFocus(0, selectedIndex, selectedFocus, upFocus, downFocus, onFocusIndex, onBlurIndex, onOpenMenu),
            )
        }
        shelf.forEachIndexed { index, entry ->
            if (index == 1) ShelfDivider(layout)
            key(entry.itemKey) {
                val style = CapsuleStyle(
                    width = layout.width(index),
                    height = layout.height,
                    hero = layout.isWide(index),
                    focused = entry.itemKey == focusedKey,
                    tint = if (index == selectedIndex) tint else OverwatchColors.Pill,
                )
                val capsuleModifier = rememberCapsuleFocus(
                    index, selectedIndex, selectedFocus, upFocus, downFocus, onFocusIndex, onBlurIndex, onOpenMenu,
                ).testTag("home_shelf_$index")
                when (entry) {
                    is ResumeShelfEntry -> ResumeCapsule(
                        entry = entry,
                        style = style,
                        imageLoader = imageLoader,
                        onOptions = { onOptions(entry) },
                        onClick = { onLaunch(entry) },
                        modifier = capsuleModifier,
                    )
                    is ShelfEntry -> AppCapsule(
                        app = entry.app,
                        style = style,
                        imageLoader = imageLoader,
                        removeRecent = { onRemove(entry) },
                        onClick = { onLaunch(entry) },
                        modifier = capsuleModifier,
                    )
                    is MediaShelfEntry -> MediaCapsule(
                        entry = entry,
                        style = style,
                        imageLoader = imageLoader,
                        onOptions = { onOptions(entry) },
                        okLabel = if (entry.canResume && preferences.resumePlex) "Resume" else "Details",
                        onClick = { onLaunch(entry) },
                        modifier = capsuleModifier,
                    )
                    is GameShelfEntry -> GameCapsule(
                        entry = entry.entry,
                        hostId = hostId.orEmpty(),
                        style = style,
                        imageLoader = imageLoader,
                        removeRecent = { onRemove(entry) },
                        onClick = { onLaunch(entry) },
                        modifier = capsuleModifier,
                    )
                    is VideoShelfEntry -> VideoCapsule(
                        video = entry.video,
                        style = style,
                        imageLoader = imageLoader,
                        onOptions = { onOptions(entry) },
                        okLabel = "Play",
                        onClick = { onLaunch(entry) },
                        modifier = capsuleModifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun ShelfDivider(layout: ShelfLayout) {
    Box(
        Modifier
            .padding(horizontal = layout.dividerPadding)
            .width(ShelfLayout.DIVIDER_WIDTH)
            .height(layout.dividerHeight)
            .background(dividerBrush),
    )
}

@Composable
private fun rememberCapsuleFocus(
    index: Int,
    selectedIndex: Int,
    selectedFocus: FocusRequester,
    upFocus: FocusRequester,
    downFocus: () -> FocusRequester,
    onFocusIndex: (Int) -> Unit,
    onBlurIndex: (Int) -> Unit,
    onOpenMenu: () -> Unit,
): Modifier {
    val focusIndex by rememberUpdatedState(onFocusIndex)
    val blurIndex by rememberUpdatedState(onBlurIndex)
    val openMenu by rememberUpdatedState(onOpenMenu)
    val isSelected = index == selectedIndex
    return remember(index, isSelected, selectedFocus, upFocus, downFocus) {
        Modifier
            .then(if (isSelected) Modifier.focusRequester(selectedFocus) else Modifier)
            .focusProperties {
                up = upFocus
                down = downFocus()
            }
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
