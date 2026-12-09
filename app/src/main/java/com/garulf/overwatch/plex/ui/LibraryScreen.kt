package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed as rowItemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors

const val SIGNED_OUT_MOVIES = "Connect Plex to see your movies here."
const val SIGNED_OUT_SHOWS = "Connect Plex to see your shows here."
const val SIGN_IN_LABEL = "Sign in to Plex"
const val UNREACHABLE_NOTE = "Plex server unreachable. Showing what was saved."
const val NEEDS_SIGN_IN_NOTE = "Plex signed this TV out. Sign in again in Settings."

private const val COLUMNS = 7
private const val FOCUS_ATTEMPTS = 20
private val POSTER_GRID_WIDTH = 891.dp

fun noteFor(status: PlexStatus): String? = when (status) {
    PlexStatus.Unreachable -> UNREACHABLE_NOTE
    PlexStatus.NeedsSignIn -> NEEDS_SIGN_IN_NOTE
    else -> null
}

fun pageFor(item: PlexItem): Page =
    if (item.kind == PlexKind.SHOW) Page.Show(item.ratingKey) else Page.Details(item.ratingKey)

@Composable
fun LibraryScreen(
    kind: PlexKind,
    viewModel: LibraryViewModel,
    imageLoader: ImageLoader,
    overlayOpen: Boolean,
    onOpenMenu: () -> Unit,
    onOpenPage: (Page) -> Unit,
    onSignIn: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.onOpen() }
    if (state.status == PlexStatus.SignedOut) {
        SignedOut(kind, onSignIn, onOpenMenu)
        return
    }
    Library(kind, state, viewModel::setSort, imageLoader, overlayOpen, onOpenMenu, onOpenPage)
}

@Composable
private fun Library(
    kind: PlexKind,
    state: LibraryUiState,
    onSort: (LibrarySort) -> Unit,
    imageLoader: ImageLoader,
    overlayOpen: Boolean,
    onOpenMenu: () -> Unit,
    onOpenPage: (Page) -> Unit,
) {
    val items = state.items.orEmpty()
    var restoreId by rememberSaveable { mutableStateOf<String?>(null) }
    var focusedItem by remember { mutableStateOf<PlexItem?>(null) }
    val gridState = rememberLazyGridState()
    val restoreFocus = remember { FocusRequester() }
    val overlayOpenNow by rememberUpdatedState(overlayOpen)
    val posterIds = items.map { posterId(it) }
    val continueIds = state.continueItems.map { continueId(it) }
    val target = restoreId?.takeIf { it in posterIds || it in continueIds }
        ?: continueIds.firstOrNull() ?: posterIds.firstOrNull()

    LaunchedEffect(items.isEmpty(), state.continueItems.isEmpty()) {
        if (target == null) return@LaunchedEffect
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if (overlayOpenNow || restoreFocus.requestFocusIfAttached()) return@LaunchedEffect
        }
    }

    Column(Modifier.fillMaxSize().focusGroup()) {
        Header(kind, items.size, state.sort, onSort, onOpenMenu, focusedItem, state.status)
        LibraryGrid(
            items = items,
            continueItems = state.continueItems,
            target = target,
            gridState = gridState,
            restoreFocus = restoreFocus,
            imageLoader = imageLoader,
            onOpenMenu = onOpenMenu,
            onOpenPage = onOpenPage,
            onFocused = { id, item ->
                restoreId = id
                focusedItem = item
            },
        )
    }
}

private fun posterId(item: PlexItem) = "p:${item.ratingKey}"

private fun continueId(item: PlexItem) = "c:${item.ratingKey}"

@Composable
private fun Header(
    kind: PlexKind,
    count: Int,
    sort: LibrarySort,
    onSort: (LibrarySort) -> Unit,
    onOpenMenu: () -> Unit,
    focused: PlexItem?,
    status: PlexStatus,
) {
    val noun = if (kind == PlexKind.SHOW) "shows" else "films"
    Column(Modifier.padding(start = 27.dp, end = 27.dp, top = 24.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = if (kind == PlexKind.SHOW) "TV Shows" else "Movies",
                color = OverwatchColors.Text,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(text = "$count $noun from Plex", color = OverwatchColors.Muted, fontSize = 9.sp)
        }
        noteFor(status)?.let { Text(text = it, color = OverwatchColors.Muted, fontSize = 9.sp, modifier = Modifier.padding(top = 2.dp)) }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LibrarySort.entries.forEachIndexed { index, option ->
                    SortPill(option.label, option == sort, { onSort(option) }, onLeft = onOpenMenu.takeIf { index == 0 })
                }
            }
            FocusedInfo(focused, Modifier.weight(1f))
        }
    }
}

@Composable
private fun FocusedInfo(item: PlexItem?, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        if (item == null) return@Row
        Text(
            text = item.title,
            color = OverwatchColors.Text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(
            text = posterInfo(item),
            color = OverwatchColors.Soft.copy(alpha = 0.62f),
            fontSize = 8.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.1.sp,
            maxLines = 1,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
private fun SortPill(label: String, selected: Boolean, onClick: () -> Unit, onLeft: (() -> Unit)?) {
    var focused by remember { mutableStateOf(false) }
    val background = when {
        focused -> OverwatchColors.Text
        selected -> OverwatchColors.Accent
        else -> OverwatchColors.Pill
    }
    Text(
        text = label,
        color = if (focused) OverwatchColors.Background else OverwatchColors.Text,
        fontSize = 9.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.08.sp,
        modifier = Modifier
            .background(background, RoundedCornerShape(50))
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event -> consumeLeft(event, onLeft) }
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp),
    )
}

private fun consumeLeft(event: KeyEvent, onLeft: (() -> Unit)?): Boolean {
    if (onLeft == null || event.key != Key.DirectionLeft) return false
    if (event.type == KeyEventType.KeyDown) onLeft()
    return true
}

@Composable
private fun LibraryGrid(
    items: List<PlexItem>,
    continueItems: List<PlexItem>,
    target: String?,
    gridState: LazyGridState,
    restoreFocus: FocusRequester,
    imageLoader: ImageLoader,
    onOpenMenu: () -> Unit,
    onOpenPage: (Page) -> Unit,
    onFocused: (String, PlexItem) -> Unit,
) {
    fun attach(id: String) = if (id == target) Modifier.focusRequester(restoreFocus) else Modifier
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(COLUMNS),
        contentPadding = PaddingValues(start = 27.dp, end = 27.dp, top = 8.dp, bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(8.5.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.width(POSTER_GRID_WIDTH + 54.dp),
    ) {
        if (continueItems.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "continue") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel("Continue watching")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.5.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                        rowItemsIndexed(continueItems, key = { _, item -> continueId(item) }) { index, item ->
                            val id = continueId(item)
                            ContinueCard(
                                item = item,
                                imageLoader = imageLoader,
                                onClick = { onOpenPage(Page.Details(item.ratingKey)) },
                                onFocused = { onFocused(id, item) },
                                modifier = attach(id).onPreviewKeyEvent { consumeLeft(it, onOpenMenu.takeIf { index == 0 }) },
                            )
                        }
                    }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }, key = "posters-label") { SectionLabel("Library") }
        itemsIndexed(items, key = { _, item -> posterId(item) }) { index, item ->
            val id = posterId(item)
            PosterCard(
                item = item,
                imageLoader = imageLoader,
                onClick = { onOpenPage(pageFor(item)) },
                onFocused = { onFocused(id, item) },
                modifier = attach(id).onPreviewKeyEvent { consumeLeft(it, onOpenMenu.takeIf { index % COLUMNS == 0 }) },
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        color = OverwatchColors.Muted,
        fontSize = 8.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.14.em,
    )
}

@Composable
private fun SignedOut(kind: PlexKind, onSignIn: () -> Unit, onOpenMenu: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        focus.requestFocusIfAttached()
    }
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Text(
            text = if (kind == PlexKind.SHOW) "TV Shows" else "Movies",
            color = OverwatchColors.Text,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = if (kind == PlexKind.SHOW) SIGNED_OUT_SHOWS else SIGNED_OUT_MOVIES,
            color = OverwatchColors.Muted,
            fontSize = 12.sp,
        )
        var focused by remember { mutableStateOf(false) }
        Text(
            text = SIGN_IN_LABEL,
            color = if (focused) OverwatchColors.Background else OverwatchColors.Text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .testTag(SIGN_IN_TAG)
                .focusRequester(focus)
                .onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { consumeLeft(it, onOpenMenu) }
                .background(if (focused) OverwatchColors.Text else OverwatchColors.Accent, RoundedCornerShape(50))
                .clickable(interactionSource = null, indication = null, onClick = onSignIn)
                .padding(horizontal = 16.dp, vertical = 7.dp),
        )
    }
}

const val SIGN_IN_TAG = "library-sign-in"
