package com.garulf.overwatch.plex.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.watchlater.libraryId
import com.garulf.overwatch.plex.PlexBrowser
import com.garulf.overwatch.plex.PlexCollection
import com.garulf.overwatch.plex.PlexDiscovery
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.LibraryNote
import com.garulf.overwatch.ui.LibraryTabs
import com.garulf.overwatch.ui.TabContent
import com.garulf.overwatch.ui.TabPill
import com.garulf.overwatch.ui.LIBRARY_EDGE
import com.garulf.overwatch.ui.libraryBackground
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors

private enum class ClientTab(val label: String) {
    RECOMMENDED("Recommended"), LIBRARY("Library"), COLLECTIONS("Collections"), HISTORY("Recently played"), CHANNELS("Channels"),
}

@Composable
internal fun PlexClient(
    browser: PlexBrowser,
    viewer: PlexViewer,
    state: LibraryUiState,
    imageLoader: ImageLoader,
    overlayOpen: Boolean,
    onOpenMenu: () -> Unit,
    onOpenPage: (Page) -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(ClientTab.RECOMMENDED) }
    val tabState = rememberSaveableStateHolder()
    val tabs = remember { FocusRequester() }
    val entry = remember { FocusRequester() }
    var discovery by remember { mutableStateOf<PlexDiscovery?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var hasFocus by remember { mutableStateOf(false) }
    LaunchedEffect(overlayOpen) {
        if (overlayOpen) return@LaunchedEffect
        withFrameNanos {}
        if (!hasFocus) tabs.requestFocusIfAttached()
    }
    LaunchedEffect(browser, viewer) {
        discovery = browser.discover(viewer)
        loaded = true
    }
    Column(Modifier.fillMaxSize().libraryBackground().onFocusChanged { hasFocus = it.hasFocus }.focusRestorer(tabs).focusGroup()) {
        LibraryTabs(
            tabs = ClientTab.entries,
            selected = tab,
            label = { it.label },
            count = { if (it == ClientTab.LIBRARY) state.total ?: 0 else 0 },
            onSelect = { tab = it },
            onOpenMenu = onOpenMenu,
            contentFocus = entry,
            pillModifier = { if (it == tab) Modifier.focusRequester(tabs) else Modifier },
            modifier = Modifier.background(OverwatchColors.Deep).padding(bottom = 10.dp),
        )
        noteFor(state.status, !state.items.isNullOrEmpty())?.let { LibraryNote(it) }
        TabContent(
            tab, key = { it }, order = { it.ordinal },
            modifier = Modifier.weight(1f).focusRequester(entry).focusGroup(),
        ) { shown, active ->
            if (active) tabState.SaveableStateProvider(shown.name) {
                val destination = Modifier.fillMaxSize()
                when (shown) {
                    ClientTab.RECOMMENDED -> {
                        val shelves = remember(state.items, state.continueItems, discovery) {
                            recommendedShelves(state, discovery?.shelves.orEmpty())
                        }
                        if (shelves.isEmpty()) BrowseMessage(libraryMessage(state, loaded))
                        else PlexRecommended(shelves, imageLoader, tabs, overlayOpen, onOpenMenu, onOpenPage, destination)
                    }
                    ClientTab.LIBRARY -> {
                        if (state.items == null) BrowseMessage(libraryMessage(state, loaded))
                        else ClientLibrary(
                            state.items, discovery?.sections.orEmpty(), imageLoader, tabs,
                            overlayOpen, onOpenMenu, onOpenPage, destination,
                            movieLibrary = viewer.libraryId().takeIf { browser.kind == com.garulf.overwatch.plex.PlexKind.MOVIE },
                        )
                    }
                    ClientTab.COLLECTIONS -> Collections(
                        browser, viewer, tabs, imageLoader, overlayOpen, onOpenMenu, onOpenPage, destination,
                    )
                    ClientTab.CHANNELS -> Channels(browser, viewer, state.items.orEmpty(), tabs, onOpenMenu)
                    ClientTab.HISTORY -> History(browser, tabs, imageLoader, overlayOpen, onOpenMenu, onOpenPage, destination)
                }
            }
        }
    }
}

private fun libraryMessage(state: LibraryUiState, loaded: Boolean) = when {
    state.status == PlexStatus.Unreachable -> PLEX_UNREACHABLE_MESSAGE
    state.items == null || !loaded -> "Loading library…"
    else -> "No titles in this library."
}

@Composable
internal fun BrowseMessage(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = OverwatchColors.Soft, fontSize = 14.sp)
    }
}

@Composable
private fun History(
    browser: PlexBrowser,
    tabs: FocusRequester,
    imageLoader: ImageLoader,
    overlayOpen: Boolean,
    onOpenMenu: () -> Unit,
    onOpenPage: (Page) -> Unit,
    modifier: Modifier,
) {
    val titles by browser.history.collectAsStateWithLifecycle(initialValue = null)
    var refreshed by remember { mutableStateOf(false) }
    LaunchedEffect(browser) {
        browser.refreshHistory()
        refreshed = true
    }
    val items = titles
    if (items == null) {
        BrowseMessage(if (refreshed) "Couldn't load recently played titles." else "Loading recently played titles…")
    } else {
        ClientGrid(items, "Recently played", true, imageLoader, tabs, overlayOpen, onOpenMenu, onOpenPage, modifier)
    }
}

@Composable
private fun Collections(
    browser: PlexBrowser,
    viewer: PlexViewer,
    tabs: FocusRequester,
    imageLoader: ImageLoader,
    overlayOpen: Boolean,
    onOpenMenu: () -> Unit,
    onOpenPage: (Page) -> Unit,
    modifier: Modifier,
) {
    var collections by remember { mutableStateOf<List<PlexCollection>?>(null) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var restoreKey by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(browser, viewer) {
        collections = browser.collections(viewer)
        failed = collections == null
    }
    val available = collections
    val collection = available?.firstOrNull { it.key == selected }
    when {
        failed -> BrowseMessage("Couldn't load collections.")
        available == null -> BrowseMessage("Loading collections…")
        available.isEmpty() -> BrowseMessage("No collections in this library.")
        collection == null -> CollectionGrid(
            available, imageLoader, tabs, overlayOpen, onOpenMenu,
            onSelect = { selected = it.key }, restoreKey = restoreKey, modifier = modifier,
        )
        else -> key(collection.key) {
            val close = {
                restoreKey = collection.key
                selected = null
            }
            BackHandler(enabled = !overlayOpen, onBack = close)
            var titles by remember { mutableStateOf<List<PlexItem>?>(null) }
            var unavailable by remember { mutableStateOf(false) }
            val back = remember { FocusRequester() }
            val grid = remember { FocusRequester() }
            var entering by rememberSaveable { mutableStateOf(true) }
            LaunchedEffect(collection.key) {
                titles = browser.contents(viewer, collection.key)
                unavailable = titles == null
            }
            LaunchedEffect(titles, overlayOpen, unavailable) {
                if (!entering || overlayOpen || titles == null && !unavailable) return@LaunchedEffect
                withFrameNanos {}
                if (titles.isNullOrEmpty() || !grid.requestFocusIfAttached()) back.requestFocusIfAttached()
                entering = false
            }
            Column(modifier.fillMaxSize()) {
                TabPill(
                    label = "All collections", selected = false, onClick = close,
                    modifier = Modifier.padding(start = LIBRARY_EDGE - 12.dp, top = 12.dp)
                        .focusRequester(back).focusProperties { up = tabs },
                )
                val items = titles
                if (items != null) {
                    ClientGrid(
                        items, collection.title, false, imageLoader, back, overlayOpen,
                        onOpenMenu, onOpenPage, Modifier.focusRequester(grid),
                    )
                } else BrowseMessage(if (unavailable) "Couldn't load this collection." else "Loading collection…")
            }
        }
    }
}
