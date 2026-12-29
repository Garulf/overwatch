package com.garulf.overwatch.next.home

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import com.garulf.overwatch.next.theme.CARD_GAP
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextMotion
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.ui.LocalLowEffects

internal fun nextRowTag(key: String) = "next-row-$key"

internal fun nextCardTag(row: String, key: String) = "next-card-$row-$key"

private val FOCUSED_ROW_Y = 88.dp
private const val ROWS_KEPT_ABOVE = 1
private const val ROWS_KEPT_BELOW = 2

/** Rows scroll only as far as it takes to keep the focused card inside the screen's margins. */
@OptIn(ExperimentalFoundationApi::class)
internal class MarginSpec(private val margin: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val end = offset + size - (containerSize - margin)
        return when {
            offset < margin -> offset - margin
            end > 0f -> end
            else -> 0f
        }
    }
}

/**
 * The rows under the hero. At rest ([restingY] is set) the first one peeks in below it; otherwise the
 * focused row sits under the top bar and the rows above it fade out.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NextRows(
    rows: List<NextRow>,
    focus: NextRowsFocus,
    restingY: Dp?,
    up: () -> FocusRequester?,
    actions: EntryActions,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier,
) {
    val lowEffects = LocalLowEffects.current
    val focusedRow = focus.rowIndex(rows)
    val resting = restingY != null
    val motion = remember { RowsMotion(resting) }
    val top by animateDpAsState(
        targetValue = restingY ?: (FOCUSED_ROW_Y - rowTop(rows, focusedRow)),
        animationSpec = if (motion.wasResting != resting) NextMotion.handoff(lowEffects) else NextMotion.scroll(lowEffects),
        label = "nextRows",
    )
    SideEffect { motion.wasResting = resting }
    val spec = with(LocalDensity.current) { remember(this) { MarginSpec(SAFE_X.toPx()) } }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
        Column(
            modifier
                .wrapContentHeight(Alignment.Top, unbounded = true)
                .fillMaxWidth()
                .graphicsLayer { translationY = top.toPx() },
            verticalArrangement = Arrangement.spacedBy(ROW_GAP),
        ) {
            rows.forEachIndexed { index, row ->
                key(row.key) {
                    if (index in focusedRow - ROWS_KEPT_ABOVE..focusedRow + ROWS_KEPT_BELOW) {
                        NextRowView(
                            row = row,
                            hidden = !resting && index < focusedRow,
                            focus = focus,
                            above = { if (index == 0) up() else focus.destination(rows[index - 1]) },
                            below = { focus.destination(rows.getOrNull(index + 1)) },
                            actions = actions,
                            imageLoader = imageLoader,
                        )
                    } else {
                        Spacer(Modifier.height(row.height))
                    }
                }
            }
        }
    }
}

private class RowsMotion(var wasResting: Boolean)

@Composable
private fun NextRowView(
    row: NextRow,
    hidden: Boolean,
    focus: NextRowsFocus,
    above: () -> FocusRequester?,
    below: () -> FocusRequester?,
    actions: EntryActions,
    imageLoader: ImageLoader,
) {
    val alpha by animateFloatAsState(if (hidden) 0f else 1f, NextMotion.focus(LocalLowEffects.current), label = "nextRowAlpha")
    val slot = remember(focus, row.key) { focus.slot(row.key) }
    Column(Modifier.height(row.height).testTag(nextRowTag(row.key)).graphicsLayer { this.alpha = alpha }) {
        BasicText(
            text = row.heading,
            style = NextType.row.copy(color = LocalNextTokens.current.screen),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = SAFE_X).height(ROW_HEADING_HEIGHT),
        )
        LazyRow(
            state = slot.list,
            contentPadding = PaddingValues(horizontal = SAFE_X),
            horizontalArrangement = Arrangement.spacedBy(CARD_GAP),
            modifier = Modifier.fillMaxWidth().height(row.height - ROW_HEADING_HEIGHT).focusGroup(),
        ) {
            itemsIndexed(row.entries, key = { _, entry -> entry.key }, contentType = { _, _ -> row.shape }) { index, entry ->
                val requester = remember { FocusRequester() }
                DisposableEffect(entry.key, slot) {
                    slot.cards[entry.key] = requester
                    onDispose { slot.cards.remove(entry.key, requester) }
                }
                var focused by remember { mutableStateOf(false) }
                NextEntryCard(
                    entry = entry,
                    shape = row.shape,
                    focused = focused,
                    actions = actions,
                    imageLoader = imageLoader,
                    modifier = Modifier
                        .testTag(nextCardTag(row.key, entry.key))
                        .focusRequester(requester)
                        .focusProperties {
                            up = above() ?: FocusRequester.Cancel
                            down = below() ?: FocusRequester.Cancel
                            if (index == 0) left = FocusRequester.Cancel
                            if (index == row.entries.lastIndex) right = FocusRequester.Cancel
                        }
                        .onFocusChanged {
                            focused = it.isFocused
                            if (it.isFocused) focus.focused(row, index)
                        },
                )
            }
        }
    }
}
