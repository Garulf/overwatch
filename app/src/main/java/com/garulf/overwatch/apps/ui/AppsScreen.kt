package com.garulf.overwatch.apps.ui

import com.garulf.overwatch.ui.rememberLetterJump
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.ui.LIBRARY_CAPSULE_WIDTH
import com.garulf.overwatch.ui.LIBRARY_EDGE
import com.garulf.overwatch.ui.LIBRARY_GRID_BOTTOM
import com.garulf.overwatch.ui.LIBRARY_GRID_TOP
import com.garulf.overwatch.ui.LibraryNote
import com.garulf.overwatch.ui.LibraryGridFocus
import com.garulf.overwatch.ui.LibraryTabs
import com.garulf.overwatch.ui.TabContent
import com.garulf.overwatch.ui.gridMetrics
import com.garulf.overwatch.ui.libraryBackground
import com.garulf.overwatch.ui.isFirstColumn
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.ui.footer.BrowseFooterHints
import com.garulf.overwatch.ui.footer.FooterScreenHints
import com.garulf.overwatch.ui.requestFocusIfAttached

internal const val NO_APPS_MESSAGE = "No apps to show. Manage hidden apps in Settings > Home rows."

private const val TILE_FOCUS_ATTEMPTS = 20

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun AppsScreen(viewModel: AppsViewModel, imageLoader: ImageLoader, overlayOpen: Boolean, onOpenMenu: () -> Unit) {
    val apps by viewModel.apps.collectAsStateWithLifecycle()
    val order by viewModel.order.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    var focusedIndex by rememberSaveable { mutableIntStateOf(0) }
    val tileFocus = remember { FocusRequester() }
    val gridFocus = remember(order) { LibraryGridFocus() }
    val pillFocus = remember { FocusRequester() }
    var tileFocusPlaced by remember { mutableStateOf(false) }
    var screenHasFocus by remember { mutableStateOf(false) }
    val appList = apps
    val hasTiles by rememberUpdatedState(!appList.isNullOrEmpty())

    LaunchedEffect(appList?.size, overlayOpen) {
        if (appList == null) return@LaunchedEffect
        if (appList.isEmpty()) {
            withFrameNanos {}
            if (!overlayOpen && !screenHasFocus) pillFocus.requestFocusIfAttached()
            return@LaunchedEffect
        }
        repeat(TILE_FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if (overlayOpen || screenHasFocus && tileFocusPlaced) return@LaunchedEffect
            val placed = tileFocus.requestFocusIfAttached()
            if (placed) {
                tileFocusPlaced = true
                return@LaunchedEffect
            }
        }
    }

    FooterScreenHints(BrowseFooterHints) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .libraryBackground()
                .onFocusChanged { screenHasFocus = it.hasFocus }
                .focusRestorer { if (hasTiles) tileFocus else pillFocus }
                .focusGroup(),
        ) {
            val grid = remember(maxWidth) { gridMetrics(maxWidth - LIBRARY_EDGE * 2, LIBRARY_CAPSULE_WIDTH) }
            Column(Modifier.fillMaxSize()) {
                LibraryTabs(
                    tabs = AppOrder.entries,
                    selected = order,
                    label = ::orderLabel,
                    onSelect = viewModel::setOrder,
                    onOpenMenu = onOpenMenu,
                    contentFocus = gridFocus.entry.takeIf { hasTiles },
                    pillModifier = { if (it == order) Modifier.focusRequester(pillFocus) else Modifier },
                )
                if (appList != null && appList.isEmpty()) {
                    LibraryNote(NO_APPS_MESSAGE)
                } else if (appList != null) {
                    val selected = focusedIndex.coerceIn(0, appList.lastIndex)
                    TabContent(
                        state = OrderedApps(order, appList),
                        key = { it.order },
                        order = { it.ordinal },
                        modifier = Modifier.fillMaxSize(),
                    ) { tab, active ->
                        val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
                        val jump = rememberLetterJump(gridState, remember(tab) {
                            if (tab.order == AppOrder.A_TO_Z) tab.apps.map { it.label } else emptyList()
                        })
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(grid.columns),
                            contentPadding = PaddingValues(start = LIBRARY_EDGE, end = LIBRARY_EDGE, top = LIBRARY_GRID_TOP, bottom = LIBRARY_GRID_BOTTOM),
                            horizontalArrangement = Arrangement.spacedBy(grid.horizontalGap),
                            verticalArrangement = Arrangement.spacedBy(grid.verticalGap),
                            modifier = Modifier.fillMaxSize()
                                .then(if (active) Modifier.focusRequester(gridFocus.group) else Modifier)
                                .focusRestorer()
                                .focusGroup(),
                        ) {
                            itemsIndexed(tab.apps, key = { _, app -> app.packageName }) { index, app ->
                                AppTile(
                                    app = app,
                                    imageLoader = imageLoader,
                                    onClick = { viewModel.launch(app) },
                                    okLabel = "Launch",
                                    onOpenMenu = onOpenMenu.takeIf { isFirstColumn(index, grid.columns) },
                                    onFocusChange = { if (it) focusedIndex = index },
                                    modifier = jump.tile(index)
                                        .then(if (active && index == selected) Modifier.focusRequester(tileFocus) else Modifier)
                                        .then(if (index < grid.columns) gridFocus.firstRow(pillFocus) else Modifier),
                                )
                            }
                        }
                    }
                }
            }
            MessageBar(message, Modifier.align(Alignment.BottomEnd))
        }
    }
}

private data class OrderedApps(val order: AppOrder, val apps: List<LaunchableApp>)

internal fun orderLabel(order: AppOrder): String = when (order) {
    AppOrder.A_TO_Z -> "A to Z"
    AppOrder.MOST_USED -> "Most used"
}
