package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexShelf
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.PAGE_EDGE
import com.garulf.overwatch.ui.SectionHeader
import com.garulf.overwatch.ui.consumeLeft
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.ui.launcherScreenSize
import com.garulf.overwatch.ui.requestFocusIfAttached

private const val CONTINUING = "continue"
private const val MAX_ROW = 24

internal fun recommendedShelves(state: LibraryUiState, server: List<PlexShelf>): List<PlexShelf> = buildList {
    if (state.continueItems.isNotEmpty()) add(PlexShelf(CONTINUING, "Continue Watching", state.continueItems))
    if (server.isNotEmpty()) {
        addAll(server)
    } else {
        val titles = state.items.orEmpty()
        val recent = titles.take(MAX_ROW)
        if (recent.isNotEmpty()) add(PlexShelf("recent", "Recently Added", recent))
        val unseen = titles.asSequence().filterNot(::isWatched).take(MAX_ROW).toList()
        if (unseen.isNotEmpty() && unseen != recent) add(PlexShelf("unwatched", "Unwatched", unseen))
    }
}

@Composable
internal fun PlexRecommended(
    shelves: List<PlexShelf>,
    imageLoader: ImageLoader,
    tabs: FocusRequester,
    overlayOpen: Boolean,
    onOpenMenu: () -> Unit,
    onOpenPage: (Page) -> Unit,
    modifier: Modifier = Modifier,
) {
    val list = rememberLazyListState()
    var savedRow by rememberSaveable { mutableStateOf<String?>(null) }
    var savedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val target = remember { FocusRequester() }
    var focusedKey by remember { mutableStateOf<String?>(null) }
    var focusedRow by remember { mutableStateOf<String?>(null) }
    val focused = shelves.firstOrNull { it.id == focusedRow }?.items?.firstOrNull { it.ratingKey == focusedKey }
    LaunchedEffect(focused, overlayOpen) {
        if (focused == null && focusedKey != null && !overlayOpen) {
            focusedKey = null
            focusedRow = null
            tabs.requestFocusIfAttached()
        }
    }
    val posterWidth = (launcherScreenSize().height * 0.21f).coerceIn(82.dp, 129.dp)
    val returning = shelves.indexOfFirst { row -> row.id == savedRow && row.items.any { it.ratingKey == savedKey } }
    LaunchedEffect(returning, overlayOpen) {
        if (returning < 0 || overlayOpen) return@LaunchedEffect
        list.scrollToItem(returning)
    }
    LaunchedEffect(focusedRow) {
        val index = shelves.indexOfFirst { it.id == focusedRow }
        if (index >= 0 && list.firstVisibleItemIndex != index) list.animateScrollToItem(index)
    }
    Column(modifier.fillMaxSize()) {
        PlexSpotlight(focused ?: shelves.first().items.first(), imageLoader)
        LazyColumn(state = list, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 25.dp)) {
            itemsIndexed(shelves, key = { _, shelf -> shelf.id }) { rowIndex, shelf ->
                val rowState = rememberLazyListState()
                val index = if (rowIndex == returning) shelf.items.indexOfFirst { it.ratingKey == savedKey } else -1
                LaunchedEffect(index, overlayOpen) {
                    if (index < 0 || overlayOpen) return@LaunchedEffect
                    rowState.scrollToItem(index)
                    repeat(12) {
                        withFrameNanos {}
                        if (target.requestFocusIfAttached()) {
                            savedKey = null
                            savedRow = null
                            return@LaunchedEffect
                        }
                    }
                }
                Column {
                    SectionHeader(shelf.title)
                    LazyRow(
                        state = rowState,
                        modifier = Modifier.fillMaxWidth().focusGroup(),
                        horizontalArrangement = Arrangement.spacedBy(13.dp),
                        contentPadding = PaddingValues(horizontal = PAGE_EDGE, vertical = 13.dp),
                    ) {
                        itemsIndexed(shelf.items, key = { _, item -> item.ratingKey }) { column, item ->
                            val openMenu = {
                                savedRow = shelf.id
                                savedKey = item.ratingKey
                                onOpenMenu()
                            }
                            val tile = Modifier
                                .then(if (column == index) Modifier.focusRequester(target) else Modifier)
                                .onFocusChanged {
                                    if (it.isFocused) {
                                        focusedKey = item.ratingKey
                                        focusedRow = shelf.id
                                    }
                                }
                                .focusProperties {
                                    canFocus = !overlayOpen
                                    if (rowIndex == 0) up = tabs
                                }
                                .onPreviewKeyEvent {
                                    consumeLeft(it, openMenu.takeIf { column == 0 && !overlayOpen })
                                }
                            val open = {
                                if (!overlayOpen) {
                                    savedRow = shelf.id
                                    savedKey = item.ratingKey
                                    onOpenPage(pageFor(item))
                                }
                            }
                            when {
                                shelf.id == CONTINUING -> ContinueCard(item, imageLoader, open, {}, tile)
                                item.kind == PlexKind.EPISODE -> EpisodeCard(
                                    item, imageLoader, false, open, tile.footerHints(FooterHint.ok("Open")),
                                )
                                else -> PosterCard(
                                    item, posterWidth, imageLoader, open, {},
                                    tile.semantics { contentDescription = item.title },
                                    showMissingTitle = true,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
