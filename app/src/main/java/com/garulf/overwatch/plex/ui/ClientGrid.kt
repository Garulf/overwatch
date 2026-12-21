package com.garulf.overwatch.plex.ui

import com.garulf.overwatch.ui.rememberLetterJump
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import com.garulf.overwatch.plex.displayItem
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.episodePath
import com.garulf.overwatch.plex.posterPath
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.LIBRARY_CAPSULE_WIDTH
import com.garulf.overwatch.ui.LIBRARY_EDGE
import com.garulf.overwatch.ui.LIBRARY_GRID_BOTTOM
import com.garulf.overwatch.ui.LIBRARY_GRID_TOP
import com.garulf.overwatch.ui.LibraryNote
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.ProgressBar
import com.garulf.overwatch.ui.RestorePoint
import com.garulf.overwatch.ui.SectionLabel
import com.garulf.overwatch.ui.art.rememberArtGlow
import com.garulf.overwatch.ui.capsuleFocus
import com.garulf.overwatch.ui.consumeLeft
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.ui.formatStatDate
import com.garulf.overwatch.ui.gridMetrics
import com.garulf.overwatch.ui.isFirstColumn
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors
import java.time.Instant
import java.time.ZoneId

private data class ClientCell(val item: PlexItem, val position: Int, val span: Int)

private fun gridCells(items: List<PlexItem>, columns: Int, episodesOnly: Boolean): List<ClientCell> {
    var position = 0
    return items.map { item ->
        val span = if (!episodesOnly && item.kind == PlexKind.EPISODE && columns > 1) 2 else 1
        val remaining = columns - position % columns
        if (remaining < span) position += remaining
        ClientCell(item, position, span).also { position += span }
    }
}

@Composable
internal fun ClientGrid(
    items: List<PlexItem>,
    heading: String,
    history: Boolean,
    imageLoader: ImageLoader,
    up: FocusRequester,
    overlayOpen: Boolean,
    onOpenMenu: () -> Unit,
    onOpenPage: (Page) -> Unit,
    modifier: Modifier = Modifier,
    alphabetical: Boolean = false,
) {
    val tabFocus = up
    val state = rememberLazyGridState()
    val jump = rememberLetterJump(state, remember(items, alphabetical) {
        if (alphabetical) items.map { it.titleSort ?: it.title } else emptyList()
    }, offset = 1)
    val saved = rememberSaveable(saver = RestorePoint.Saver) { RestorePoint(null) }
    var pending by remember { mutableStateOf(saved.id) }
    val restore = remember { FocusRequester() }
    var focusedKey by remember { mutableStateOf<String?>(null) }
    var focusedIndex by remember { mutableStateOf(0) }
    LaunchedEffect(items) {
        val previous = focusedKey ?: return@LaunchedEffect
        if (items.none { it.ratingKey == previous }) {
            focusedKey = null
            pending = items.getOrNull(focusedIndex.coerceAtMost(items.lastIndex))?.ratingKey
            if (pending == null) tabFocus.requestFocusIfAttached()
        }
    }
    val index = remember(items, pending) { if (pending == null) -1 else items.indexOfFirst { it.ratingKey == pending } }
    LaunchedEffect(pending, index, overlayOpen) {
        if (overlayOpen || index < 0) return@LaunchedEffect
        withFrameNanos {}
        if (state.layoutInfo.visibleItemsInfo.none { it.key == pending }) {
            state.scrollToItem(index + 1) // The section label occupies the first grid item.
        }
        repeat(20) {
            withFrameNanos {}
            if (restore.requestFocusIfAttached()) {
                pending = null
                saved.id = null
                return@LaunchedEffect
            }
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val episodesOnly = remember(items) { items.all { it.kind == PlexKind.EPISODE } }
        val grid = remember(maxWidth, episodesOnly) {
            gridMetrics(maxWidth - LIBRARY_EDGE * 2, if (episodesOnly) 190.dp else LIBRARY_CAPSULE_WIDTH)
        }
        val cells = remember(items, grid.columns, episodesOnly) { gridCells(items, grid.columns, episodesOnly) }
        val now = remember(items, history) { Instant.now() }
        val zone = remember { ZoneId.systemDefault() }
        LazyVerticalGrid(
            state = state,
            columns = GridCells.Fixed(grid.columns),
            contentPadding = PaddingValues(start = LIBRARY_EDGE, end = LIBRARY_EDGE, top = LIBRARY_GRID_TOP, bottom = LIBRARY_GRID_BOTTOM),
            horizontalArrangement = Arrangement.spacedBy(grid.horizontalGap),
            verticalArrangement = Arrangement.spacedBy(grid.verticalGap),
            modifier = Modifier.fillMaxSize().focusRestorer().focusGroup(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { SectionLabel(heading) }
            if (cells.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    LibraryNote(if (history) "No titles played yet." else "No titles to show.")
                }
            }
            itemsIndexed(
                items = cells,
                key = { _, cell -> cell.item.ratingKey },
                span = { _, cell -> GridItemSpan(cell.span) },
                contentType = { _, cell -> cell.item.kind },
            ) { cellIndex, cell ->
                val item = cell.item
                val key = item.ratingKey
                val openMenu = {
                    pending = key
                    onOpenMenu()
                }
                val open = {
                    if (!overlayOpen) {
                        saved.id = key
                        onOpenPage(pageFor(item))
                    }
                }
                val tile = jump.tile(cellIndex)
                    .onFocusChanged {
                        if (it.isFocused) {
                            focusedKey = key
                            focusedIndex = cellIndex
                        }
                    }
                    .then(if (pending == key) Modifier.focusRequester(restore) else Modifier)
                    .focusProperties {
                        canFocus = !overlayOpen
                        if (cell.position < grid.columns) this.up = tabFocus
                    }
                    .onPreviewKeyEvent { consumeLeft(it, openMenu.takeIf { !overlayOpen && isFirstColumn(cell.position, grid.columns) }) }
                val date = if (history) item.lastViewedAt?.let { formatStatDate(it, now, zone) } else null
                if (item.kind == PlexKind.EPISODE) {
                    EpisodeTile(item, date, imageLoader, open, tile)
                } else {
                    val captioned = history || posterPath(item) == null
                    val reveal = remember { BringIntoViewRequester() }
                    var focused by remember { mutableStateOf(false) }
                    LaunchedEffect(focused, captioned) {
                        if (focused && captioned) reveal.bringIntoView()
                    }
                    Column(
                        modifier = Modifier.bringIntoViewRequester(reveal),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        PosterCard(
                            item = item,
                            width = grid.itemWidth,
                            imageLoader = imageLoader,
                            onClick = open,
                            onFocused = {},
                            modifier = tile.onFocusChanged { focused = it.isFocused }.semantics { contentDescription = item.title },
                            showMissingTitle = !captioned,
                        )
                        if (captioned) Caption(item.title, date = date)
                    }
                }
            }
        }
    }
}

@Composable
private fun EpisodeTile(
    item: PlexItem,
    date: String?,
    imageLoader: ImageLoader,
    onOpen: () -> Unit,
    modifier: Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val art = (episodePath(item.displayItem()) ?: item.grandparentArt)?.let { PlexArt(it, PlexArtSizes.EPISODE) }
    val glow = rememberArtGlow(art, imageLoader, OverwatchColors.Pill, focused && !LocalLowEffects.current)
    Column(
        modifier
            .footerHints(FooterHint.ok("Open"))
            .testTag(episodeTag(item.ratingKey))
            .onFocusChanged { focused = it.isFocused }
            .mediaClick(item, onOpen),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).capsuleFocus(focused, glow).background(OverwatchColors.Card)) {
            AsyncImage(
                model = art,
                contentDescription = null,
                imageLoader = imageLoader,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (isWatched(item)) WatchedCheck(Modifier.align(Alignment.TopStart).padding(4.dp))
            ProgressBar(progressOf(item), Modifier.align(Alignment.BottomStart))
        }
        val number = episodeSuffix(item).trim().ifBlank { "Episode" }
        val show = item.grandparentTitle
        if (show.isNullOrBlank()) Caption(number, item.title, date)
        else Caption(show, "$number · ${item.title}", date)
    }
}

@Composable
private fun Caption(title: String, subtitle: String? = null, date: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            title,
            color = OverwatchColors.Text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) {
            Text(subtitle, color = OverwatchColors.Soft, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (date != null) Text(date, color = OverwatchColors.Muted, fontSize = 9.sp, maxLines = 1)
    }
}
