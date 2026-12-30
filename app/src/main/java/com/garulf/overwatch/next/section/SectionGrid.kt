package com.garulf.overwatch.next.section

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.next.theme.CARD_GAP
import com.garulf.overwatch.next.ui.CardEntry
import com.garulf.overwatch.next.ui.MarginSpec
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.ui.consumeLeft
import com.garulf.overwatch.ui.isFirstColumn
import com.garulf.overwatch.ui.rememberLetterJump

internal fun sectionCardTag(key: String) = "next-section-$key"

internal val CONTENT_X = 74.dp
private val GRID_TOP = 76.dp
private val GRID_MARGIN = 12.dp
private val ROW_HEIGHT = 36.dp

/** How cards are laid out. [foot] is the room kept under the focused row, so that moving on scrolls by whole rows. */
internal enum class SectionLayout(val columns: Int, val shape: NextShape?, val pitch: Dp, val width: Dp, val foot: Dp) {
    POSTERS(4, NextShape.POSTER, 222.dp, 504.dp, 68.dp),
    PICTURES(2, NextShape.WIDE, 188.dp, 504.dp, 129.dp),
    SQUARES(4, NextShape.SQUARE, 166.dp, 504.dp, 178.dp),
    BANNERS(4, NextShape.BANNER, 148.dp, 816.dp, 51.dp),
    ROWS(1, null, 38.dp, 529.dp, 36.dp);

    /** What is left under the last row once its own label is counted. */
    val endPadding get() = foot - (pitch - (shape?.height ?: ROW_HEIGHT))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun <E : CardEntry> SectionGrid(
    entries: List<E>,
    layout: SectionLayout,
    letters: List<String>,
    place: CardPlace,
    focus: CardFocus,
    onRail: () -> Unit,
    click: @Composable (E) -> Modifier,
    card: @Composable (entry: E, focused: Boolean, modifier: Modifier) -> Unit,
) {
    val jump = rememberLetterJump(place.grid, letters)
    val margins = with(LocalDensity.current) { remember(this, layout) { MarginSpec(GRID_MARGIN.toPx(), layout.foot.toPx()) } }
    CompositionLocalProvider(LocalBringIntoViewSpec provides margins) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(layout.columns),
            state = place.grid,
            contentPadding = PaddingValues(start = CONTENT_X, end = GRID_MARGIN, top = GRID_MARGIN, bottom = layout.endPadding),
            horizontalArrangement = Arrangement.spacedBy(CARD_GAP),
            modifier = Modifier
                .padding(top = GRID_TOP)
                .width(CONTENT_X + layout.width + GRID_MARGIN)
                .fillMaxHeight()
                .focusGroup(),
        ) {
            itemsIndexed(entries, key = { _, entry -> entry.key }, contentType = { _, _ -> layout }) { index, entry ->
                val requester = remember { FocusRequester() }
                DisposableEffect(entry.key, focus) {
                    focus.cards[entry.key] = requester
                    onDispose { focus.cards.remove(entry.key, requester) }
                }
                var focused by remember { mutableStateOf(false) }
                val modifier = Modifier
                    .testTag(sectionCardTag(entry.key))
                    .focusRequester(requester)
                    .then(jump.tile(index))
                    .focusProperties {
                        if (index < layout.columns) up = FocusRequester.Cancel
                        if (index / layout.columns == entries.lastIndex / layout.columns) down = FocusRequester.Cancel
                        if (index % layout.columns == layout.columns - 1 || index == entries.lastIndex) right = FocusRequester.Cancel
                    }
                    .onFocusChanged {
                        focused = it.isFocused
                        if (it.isFocused) {
                            focus.card = entry.key
                            place.moveTo(entry.key, index)
                        } else if (focus.card == entry.key) {
                            focus.card = null
                        }
                    }
                    .onPreviewKeyEvent { consumeLeft(it, onRail.takeIf { isFirstColumn(index, layout.columns) }) }
                    .then(click(entry))
                Box(Modifier.height(layout.pitch)) {
                    card(entry, focused, if (layout.shape == null) modifier.height(ROW_HEIGHT) else modifier)
                }
            }
        }
    }
}
