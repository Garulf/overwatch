package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.State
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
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
import com.garulf.overwatch.ui.FilterPill
import com.garulf.overwatch.ui.GridMetrics
import com.garulf.overwatch.ui.RestorePoint
import com.garulf.overwatch.ui.consumeLeft
import com.garulf.overwatch.ui.gridMetrics
import com.garulf.overwatch.ui.isFirstColumn
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors

const val SIGNED_OUT_MOVIES = "Connect Plex to see your movies here."
const val SIGNED_OUT_SHOWS = "Connect Plex to see your shows here."
const val SIGN_IN_LABEL = "Sign in to Plex"
const val OPEN_SETTINGS_LABEL = "Open settings"

fun notLinkedMessage(name: String) = "Plex isn't set up for $name."
const val UNREACHABLE_NOTE = "Plex server unreachable. Showing what was saved."
const val NEEDS_SIGN_IN_NOTE = "Plex signed this TV out. Sign in again in Settings."

private const val FOCUS_ATTEMPTS = 20
private val POSTER_TARGET_WIDTH = 120.dp
private val SCREEN_EDGE = 27.dp
private val OUTLINE_ROOM = 6.dp

fun noteFor(status: PlexStatus, hasCache: Boolean): String? = when {
    status == PlexStatus.Unreachable && hasCache -> UNREACHABLE_NOTE
    status == PlexStatus.NeedsSignIn -> NEEDS_SIGN_IN_NOTE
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
    onOpenSettings: () -> Unit = onSignIn,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.onOpen() }
    if (state.status == PlexStatus.SignedOut) {
        EmptyState(kind, if (kind == PlexKind.SHOW) SIGNED_OUT_SHOWS else SIGNED_OUT_MOVIES, SIGN_IN_LABEL, onSignIn, onOpenMenu)
        return
    }
    if (state.status == PlexStatus.NotLinked) {
        EmptyState(kind, notLinkedMessage(state.profileName), OPEN_SETTINGS_LABEL, onOpenSettings, onOpenMenu)
        return
    }
    Library(kind, state, viewModel::setSort, imageLoader, overlayOpen, onOpenMenu, onOpenPage)
}

@OptIn(ExperimentalComposeUiApi::class)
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
    val restorePoint = rememberSaveable(saver = RestorePoint.Saver) { RestorePoint(null) }
    val focusedItem = remember { mutableStateOf<PlexItem?>(null) }
    var lastFocusedId by remember { mutableStateOf<String?>(null) }
    val gridState = rememberLazyGridState()
    val restoreFocus = remember { FocusRequester() }
    val overlayOpenNow by rememberUpdatedState(overlayOpen)
    var screenHasFocus by remember { mutableStateOf(false) }
    val ids = remember(items, state.continueItems) {
        LibraryIds(items.mapTo(HashSet()) { posterId(it) }, state.continueItems.map { continueId(it) })
    }
    val target = remember(ids) { ids.target(restorePoint.id) }
    val hasTarget = target != null
    val keepPlace = { restorePoint.id = lastFocusedId }

    LaunchedEffect(hasTarget) {
        if (!hasTarget) return@LaunchedEffect
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if (overlayOpenNow || screenHasFocus || restoreFocus.requestFocusIfAttached()) return@LaunchedEffect
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val grid = remember(maxWidth) { gridMetrics(maxWidth - SCREEN_EDGE * 2, POSTER_TARGET_WIDTH, POSTER_ASPECT) }
        Column(
            Modifier
                .fillMaxSize()
                .onFocusChanged { screenHasFocus = it.hasFocus }
                .focusRestorer { if (hasTarget) restoreFocus else FocusRequester.Default }
                .focusGroup(),
        ) {
            Header(
                kind = kind,
                total = state.total,
                sort = state.sort,
                onSort = onSort,
                onOpenMenu = { keepPlace(); onOpenMenu() },
                focused = focusedItem,
                note = noteFor(state.status, hasCache = items.isNotEmpty()),
            )
            LibraryGrid(
                items = items,
                continueItems = state.continueItems,
                target = target,
                gridState = gridState,
                restoreFocus = restoreFocus,
                imageLoader = imageLoader,
                onOpenMenu = { keepPlace(); onOpenMenu() },
                onOpenPage = { id, page -> restorePoint.id = id; onOpenPage(page) },
                onFocused = { id, item ->
                    lastFocusedId = id
                    focusedItem.value = item
                },
                grid = grid,
            )
        }
    }
}

private class LibraryIds(val posters: Set<String>, val continues: List<String>) {
    fun target(saved: String?): String? =
        saved?.takeIf { it in posters || it in continues }
            ?: continues.firstOrNull() ?: posters.firstOrNull()
}

private fun posterId(item: PlexItem) = "p:${item.ratingKey}"

private fun continueId(item: PlexItem) = "c:${item.ratingKey}"

@Composable
private fun Header(
    kind: PlexKind,
    total: Int?,
    sort: LibrarySort,
    onSort: (LibrarySort) -> Unit,
    onOpenMenu: () -> Unit,
    focused: State<PlexItem?>,
    note: String?,
) {
    Column(Modifier.padding(start = SCREEN_EDGE, end = SCREEN_EDGE, top = 24.dp, bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (kind == PlexKind.SHOW) "TV Shows" else "Movies",
                color = OverwatchColors.Text,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LibrarySort.entries.forEachIndexed { index, option ->
                    FilterPill(
                        label = option.label,
                        selected = option == sort,
                        onClick = { onSort(option) },
                        count = total.takeIf { index == 0 },
                        onLeft = onOpenMenu.takeIf { index == 0 },
                    )
                }
            }
        }
        note?.let { Text(text = it, color = OverwatchColors.Muted, fontSize = 9.sp, modifier = Modifier.padding(top = 2.dp)) }
        FocusedInfo(focused, Modifier.fillMaxWidth().height(16.dp).padding(top = 3.dp))
    }
}

@Composable
private fun FocusedInfo(focused: State<PlexItem?>, modifier: Modifier) {
    val item = focused.value
    Row(modifier, horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.CenterVertically) {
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
private fun LibraryGrid(
    items: List<PlexItem>,
    continueItems: List<PlexItem>,
    target: String?,
    gridState: LazyGridState,
    restoreFocus: FocusRequester,
    imageLoader: ImageLoader,
    onOpenMenu: () -> Unit,
    onOpenPage: (String, Page) -> Unit,
    onFocused: (String, PlexItem) -> Unit,
    grid: GridMetrics,
) {
    fun attach(id: String) = if (id == target) Modifier.focusRequester(restoreFocus) else Modifier
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(grid.columns),
        contentPadding = PaddingValues(start = SCREEN_EDGE, end = SCREEN_EDGE, top = 8.dp, bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(grid.horizontalGap),
        verticalArrangement = Arrangement.spacedBy(grid.verticalGap),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (continueItems.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "continue") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel("Continue watching")
                    LazyRow(
                        modifier = Modifier.offset(x = -OUTLINE_ROOM),
                        horizontalArrangement = Arrangement.spacedBy(grid.horizontalGap),
                        contentPadding = PaddingValues(horizontal = OUTLINE_ROOM, vertical = OUTLINE_ROOM),
                    ) {
                        rowItemsIndexed(continueItems, key = { _, item -> continueId(item) }) { index, item ->
                            val id = continueId(item)
                            ContinueCard(
                                item = item,
                                imageLoader = imageLoader,
                                onClick = { onOpenPage(id, Page.Details(item.ratingKey)) },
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
                width = grid.itemWidth,
                imageLoader = imageLoader,
                onClick = { onOpenPage(id, pageFor(item)) },
                onFocused = { onFocused(id, item) },
                modifier = attach(id).onPreviewKeyEvent { consumeLeft(it, onOpenMenu.takeIf { isFirstColumn(index, grid.columns) }) },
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
private fun EmptyState(kind: PlexKind, message: String, actionLabel: String, onAction: () -> Unit, onOpenMenu: () -> Unit) {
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
            text = message,
            color = OverwatchColors.Muted,
            fontSize = 12.sp,
        )
        var focused by remember { mutableStateOf(false) }
        Text(
            text = actionLabel,
            color = if (focused) OverwatchColors.Background else OverwatchColors.Text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .testTag(SIGN_IN_TAG)
                .focusRequester(focus)
                .onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { consumeLeft(it, onOpenMenu) }
                .background(if (focused) OverwatchColors.Text else OverwatchColors.Accent, RoundedCornerShape(50))
                .clickable(interactionSource = null, indication = null, onClick = onAction)
                .padding(horizontal = 16.dp, vertical = 7.dp),
        )
    }
}

const val SIGN_IN_TAG = "library-sign-in"
