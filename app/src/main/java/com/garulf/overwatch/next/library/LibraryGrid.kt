package com.garulf.overwatch.next.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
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
import coil3.ImageLoader
import com.garulf.overwatch.next.theme.CARD_GAP
import com.garulf.overwatch.next.ui.CardPicture
import com.garulf.overwatch.next.ui.MarginSpec
import com.garulf.overwatch.next.ui.NextCard
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.displayItem
import com.garulf.overwatch.plex.episodePath
import com.garulf.overwatch.plex.posterPath
import com.garulf.overwatch.plex.ui.ClientOrder
import com.garulf.overwatch.plex.ui.mediaClick
import com.garulf.overwatch.plex.ui.progressOf
import com.garulf.overwatch.ui.consumeLeft
import com.garulf.overwatch.ui.isFirstColumn
import com.garulf.overwatch.ui.rememberLetterJump

internal fun libraryCardTag(key: String) = "next-library-$key"

internal val CONTENT_X = 74.dp
private val GRID_TOP = 76.dp
private val GRID_MARGIN = 12.dp
private val ROW_HEIGHT = 36.dp

/** How titles are laid out. [foot] is the room kept under the focused row, so that moving on scrolls by whole rows. */
internal enum class LibraryLayout(val columns: Int, val shape: NextShape?, val pitch: Dp, val width: Dp, val foot: Dp) {
    POSTERS(4, NextShape.POSTER, 222.dp, 504.dp, 68.dp),
    EPISODES(2, NextShape.WIDE, 188.dp, 504.dp, 129.dp),
    ROWS(1, null, 38.dp, 529.dp, 36.dp);

    /** What is left under the last row once its own label is counted. */
    val endPadding get() = foot - (pitch - (shape?.height ?: ROW_HEIGHT))
}

internal fun layoutFor(entries: List<LibraryEntry>, asList: Boolean): LibraryLayout = when {
    asList || entries.all { it is LibraryEntry.Channel } -> LibraryLayout.ROWS
    entries.all { it is LibraryEntry.Title && it.item.kind == PlexKind.EPISODE } -> LibraryLayout.EPISODES
    else -> LibraryLayout.POSTERS
}

internal class LibraryClicks(val open: (LibraryEntry) -> Unit, val rail: () -> Unit)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LibraryGrid(
    page: LibraryPage,
    layout: LibraryLayout,
    place: LibraryPlace,
    focus: LibraryFocus,
    clicks: LibraryClicks,
    imageLoader: ImageLoader,
) {
    val entries = page.entries.orEmpty()
    val alphabetical = page.query.view == LibraryView.Titles && page.query.order == ClientOrder.TITLE
    val jump = rememberLetterJump(place.grid, remember(entries, alphabetical) { if (alphabetical) sortTitles(entries) else emptyList() })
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
                val open = { clicks.open(entry) }
                val click = if (entry is LibraryEntry.Title) Modifier.mediaClick(entry.item, open)
                else Modifier.clickable(interactionSource = null, indication = null, onClick = open)
                val card = Modifier
                    .testTag(libraryCardTag(entry.key))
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
                    .onPreviewKeyEvent { consumeLeft(it, clicks.rail.takeIf { isFirstColumn(index, layout.columns) }) }
                    .then(click)
                Box(Modifier.height(layout.pitch)) {
                    if (layout.shape == null) LibraryRow(entry, focused, card.height(ROW_HEIGHT))
                    else LibraryCard(entry, layout.shape, focused, imageLoader, card)
                }
            }
        }
    }
}

private fun sortTitles(entries: List<LibraryEntry>): List<String> =
    entries.map { entry -> (entry as? LibraryEntry.Title)?.item?.titleSort ?: entry.title }

@Composable
private fun LibraryCard(entry: LibraryEntry, shape: NextShape, focused: Boolean, imageLoader: ImageLoader, modifier: Modifier) {
    NextCard(
        shape = shape,
        title = entry.title,
        subtitle = entry.subtitle,
        focused = focused,
        modifier = modifier,
        progress = (entry as? LibraryEntry.Title)?.let { progressOf(it.item) } ?: 0f,
        labelled = true,
    ) {
        CardPicture(entryPicture(entry, shape), entry.title, imageLoader)
    }
}

@Composable
private fun entryPicture(entry: LibraryEntry, shape: NextShape): PlexArt? = when (entry) {
    is LibraryEntry.Title ->
        if (shape == NextShape.WIDE) (episodePath(entry.item.displayItem()) ?: entry.item.grandparentArt)?.let { PlexArt(it, PlexArtSizes.EPISODE) }
        else posterPath(entry.item)?.let { PlexArt(it, PlexArtSizes.POSTER) }
    is LibraryEntry.Group -> entry.collection.poster?.let { PlexArt(it, PlexArtSizes.POSTER) }
    is LibraryEntry.Channel -> null
}
