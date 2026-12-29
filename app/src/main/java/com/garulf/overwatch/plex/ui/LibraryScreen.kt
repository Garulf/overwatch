package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed as rowItemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import com.garulf.overwatch.plex.PlexBrowser
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.GridMetrics
import com.garulf.overwatch.ui.LIBRARY_CAPSULE_WIDTH
import com.garulf.overwatch.ui.LIBRARY_EDGE
import com.garulf.overwatch.ui.LIBRARY_GRID_BOTTOM
import com.garulf.overwatch.ui.LIBRARY_GRID_TOP
import com.garulf.overwatch.ui.LibraryGridFocus
import com.garulf.overwatch.ui.LibraryNote
import com.garulf.overwatch.ui.LibrarySetup
import com.garulf.overwatch.ui.LibraryTabs
import com.garulf.overwatch.ui.RestorePoint
import com.garulf.overwatch.ui.SectionLabel
import com.garulf.overwatch.ui.TabContent
import com.garulf.overwatch.ui.consumeLeft
import com.garulf.overwatch.ui.footer.BrowseFooterHints
import com.garulf.overwatch.ui.footer.FooterScreenHints
import com.garulf.overwatch.ui.gridMetrics
import com.garulf.overwatch.ui.isFirstColumn
import com.garulf.overwatch.ui.libraryBackground
import com.garulf.overwatch.ui.rememberLetterJump
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

const val SIGNED_OUT_MOVIES = "Connect Plex to see your movies here."
const val SIGNED_OUT_SHOWS = "Connect Plex to see your shows here."
const val SIGN_IN_LABEL = "Sign in to Plex"
const val OPEN_SETTINGS_LABEL = "Open settings"

fun notLinkedMessage(name: String) = "Plex isn't set up for $name."
const val UNREACHABLE_NOTE = "Plex server unreachable. Showing what was saved."
const val NEEDS_SIGN_IN_NOTE = "Plex signed this TV out. Sign in again in Settings."

private const val FOCUS_ATTEMPTS = 20
private val OUTLINE_ROOM = 12.dp
private val SECTION_GAP = 6.dp

fun noteFor(status: PlexStatus, hasCache: Boolean): String? = when {
    status == PlexStatus.Unreachable && hasCache -> UNREACHABLE_NOTE
    status == PlexStatus.NeedsSignIn -> NEEDS_SIGN_IN_NOTE
    else -> null
}

fun pageFor(item: PlexItem): Page = when (item.kind) {
    PlexKind.SHOW -> Page.Show(item.ratingKey)
    PlexKind.SEASON -> Page.Season(item.ratingKey)
    else -> Page.Details(item.ratingKey)
}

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
    val browser = viewModel.browser?.takeIf { state.builtIn }
    LaunchedEffect(Unit) { viewModel.onOpen() }
    FooterScreenHints(BrowseFooterHints) {
        when (state.status) {
            PlexStatus.SignedOut ->
                EmptyState(kind, if (kind == PlexKind.SHOW) SIGNED_OUT_SHOWS else SIGNED_OUT_MOVIES, SIGN_IN_LABEL, onSignIn, onOpenMenu)
            PlexStatus.NotLinked ->
                EmptyState(kind, notLinkedMessage(state.profileName), OPEN_SETTINGS_LABEL, onOpenSettings, onOpenMenu)
            else -> if (browser == null) {
                Library(state, viewModel::setSort, imageLoader, overlayOpen, onOpenMenu, onOpenPage)
            } else {
                val session = rememberViewerSession(browser)
                val viewer = session?.viewer
                when {
                    viewer != null -> key(viewer) {
                        PlexClient(browser, viewer, state, imageLoader, overlayOpen, onOpenMenu, onOpenPage)
                    }
                    session == null || state.status == PlexStatus.Loading -> BrowseMessage("Loading Plex…")
                    else -> EmptyState(kind, notLinkedMessage(state.profileName), OPEN_SETTINGS_LABEL, onOpenSettings, onOpenMenu)
                }
            }
        }
    }
}

/** Who is browsing. [viewer] is null for a profile without a Plex account. */
internal data class ViewerSession(val viewer: PlexViewer?)

/** Null until the profile's Plex account is known. */
@Composable
internal fun rememberViewerSession(browser: PlexBrowser): ViewerSession? =
    remember(browser) { browser.viewer.map(::ViewerSession) }.collectAsStateWithLifecycle(initialValue = null).value

private data class SortedLibrary(val sort: LibrarySort, val items: List<PlexItem>, val continueItems: List<PlexItem>)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Library(
    state: LibraryUiState,
    onSort: (LibrarySort) -> Unit,
    imageLoader: ImageLoader,
    overlayOpen: Boolean,
    onOpenMenu: () -> Unit,
    onOpenPage: (Page) -> Unit,
) {
    val items = state.items.orEmpty()
    val restorePoint = rememberSaveable(saver = RestorePoint.Saver) { RestorePoint(null) }
    var lastFocusedId by remember { mutableStateOf<String?>(null) }
    val restoreFocus = remember { FocusRequester() }
    val pillFocus = remember { FocusRequester() }
    val gridFocus = remember(state.sort) { LibraryGridFocus() }
    var screenHasFocus by remember { mutableStateOf(false) }
    val ids = remember(items, state.continueItems) {
        LibraryIds(items.mapTo(LinkedHashSet()) { posterId(it) }, state.continueItems.map { continueId(it) })
    }
    val target = remember(ids) { ids.target(restorePoint.id) }
    val hasTarget = target != null
    val openMenu = { restorePoint.id = lastFocusedId; onOpenMenu() }

    val loading = state.items == null && state.status == PlexStatus.Loading
    LaunchedEffect(target, loading, overlayOpen) {
        if (overlayOpen || (loading && !hasTarget)) return@LaunchedEffect
        val focus = if (hasTarget) restoreFocus else pillFocus
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if (screenHasFocus || focus.requestFocusIfAttached()) return@LaunchedEffect
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().libraryBackground()) {
        val grid = remember(maxWidth) { gridMetrics(maxWidth - LIBRARY_EDGE * 2, LIBRARY_CAPSULE_WIDTH) }
        Column(
            Modifier
                .fillMaxSize()
                .onFocusChanged { screenHasFocus = it.hasFocus }
                .focusRestorer { if (hasTarget) restoreFocus else pillFocus }
                .focusGroup(),
        ) {
            LibraryTabs(
                tabs = LibrarySort.entries,
                selected = state.sort,
                label = { it.label },
                onSelect = onSort,
                onOpenMenu = openMenu,
                count = { if (it.ordinal == 0) state.total ?: 0 else 0 },
                contentFocus = gridFocus.entry.takeIf { hasTarget },
                pillModifier = { if (it == state.sort) Modifier.focusRequester(pillFocus) else Modifier },
            )
            noteFor(state.status, hasCache = items.isNotEmpty())?.let { LibraryNote(it) }
            TabContent(
                state = SortedLibrary(state.sort, items, state.continueItems),
                key = { it.sort },
                order = { it.ordinal },
                modifier = Modifier.fillMaxWidth(),
            ) { library, active ->
                LibraryGrid(
                    library = library,
                    gridFocus = gridFocus,
                    modifier = if (active) Modifier.focusRequester(gridFocus.group) else Modifier,
                    target = target.takeIf { active },
                    restoreFocus = restoreFocus,
                    pillFocus = pillFocus,
                    imageLoader = imageLoader,
                    onOpenMenu = openMenu,
                    onOpenPage = { id, page -> restorePoint.id = id; onOpenPage(page) },
                    onFocused = { id -> lastFocusedId = id },
                    grid = grid,
                )
            }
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
private fun LibraryGrid(
    library: SortedLibrary,
    gridFocus: LibraryGridFocus,
    modifier: Modifier,
    target: String?,
    restoreFocus: FocusRequester,
    pillFocus: FocusRequester,
    imageLoader: ImageLoader,
    onOpenMenu: () -> Unit,
    onOpenPage: (String, Page) -> Unit,
    onFocused: (String) -> Unit,
    grid: GridMetrics,
) {
    fun attach(id: String) = if (id == target) Modifier.focusRequester(restoreFocus) else Modifier
    val gridState = rememberLazyGridState()
    var continueFocused by remember { mutableStateOf(false) }
    val hasContinue = library.continueItems.isNotEmpty()
    val jump = rememberLetterJump(gridState, remember(library) {
        if (library.sort == LibrarySort.A_TO_Z) library.items.map { it.titleSort ?: it.title } else emptyList()
    }, if (hasContinue) 2 else 1)
    LaunchedEffect(gridState) {
        snapshotFlow { continueFocused && gridState.firstVisibleItemScrollOffset != 0 }
            .filter { it }
            .collect { gridState.scrollToItem(0) }
    }
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(grid.columns),
        contentPadding = PaddingValues(start = LIBRARY_EDGE, end = LIBRARY_EDGE, top = LIBRARY_GRID_TOP, bottom = LIBRARY_GRID_BOTTOM),
        horizontalArrangement = Arrangement.spacedBy(grid.horizontalGap),
        verticalArrangement = Arrangement.spacedBy(grid.verticalGap),
        modifier = modifier.fillMaxWidth().focusRestorer().focusGroup(),
    ) {
        if (hasContinue) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "continue") {
                Column(verticalArrangement = Arrangement.spacedBy(SECTION_GAP)) {
                    SectionLabel("Continue watching")
                    LazyRow(
                        modifier = Modifier.offset(x = -OUTLINE_ROOM)
                            .onFocusChanged { continueFocused = it.hasFocus }
                            .focusRestorer()
                            .focusGroup(),
                        horizontalArrangement = Arrangement.spacedBy(grid.horizontalGap),
                        contentPadding = PaddingValues(horizontal = OUTLINE_ROOM, vertical = OUTLINE_ROOM),
                    ) {
                        rowItemsIndexed(library.continueItems, key = { _, item -> continueId(item) }) { index, item ->
                            val id = continueId(item)
                            ContinueCard(
                                item = item,
                                imageLoader = imageLoader,
                                onClick = { onOpenPage(id, Page.Details(item.ratingKey)) },
                                onFocused = { onFocused(id) },
                                modifier = attach(id)
                                    .then(gridFocus.firstRow(pillFocus))
                                    .onPreviewKeyEvent { consumeLeft(it, onOpenMenu.takeIf { index == 0 }) },
                            )
                        }
                    }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }, key = "posters-label") { SectionLabel("Library") }
        itemsIndexed(library.items, key = { _, item -> posterId(item) }) { index, item ->
            val id = posterId(item)
            PosterCard(
                item = item,
                width = grid.itemWidth,
                imageLoader = imageLoader,
                onClick = { onOpenPage(id, pageFor(item)) },
                onFocused = { onFocused(id) },
                modifier = jump.tile(index).then(attach(id))
                    .then(if (!hasContinue && index < grid.columns) gridFocus.firstRow(pillFocus) else Modifier)
                    .onPreviewKeyEvent { consumeLeft(it, onOpenMenu.takeIf { isFirstColumn(index, grid.columns) }) },
            )
        }
    }
}

@Composable
private fun EmptyState(kind: PlexKind, message: String, actionLabel: String, onAction: () -> Unit, onOpenMenu: () -> Unit) {
    LibrarySetup(
        if (kind == PlexKind.SHOW) MenuItem.TV_SHOWS else MenuItem.MOVIES,
        message, actionLabel, SIGN_IN_TAG, onAction, onOpenMenu, modifier = Modifier.libraryBackground(),
    )
}

const val SIGN_IN_TAG = "library-sign-in"
