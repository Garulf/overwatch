package com.garulf.overwatch.apps.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.home.BannerArt
import com.garulf.overwatch.home.BannerArtStyle
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.apps.ArtKind
import com.garulf.overwatch.ui.LIBRARY_CAPSULE_WIDTH
import com.garulf.overwatch.ui.LIBRARY_EDGE
import com.garulf.overwatch.ui.LIBRARY_GRID_BOTTOM
import com.garulf.overwatch.ui.LIBRARY_GRID_TOP
import com.garulf.overwatch.ui.LibraryTabs
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.TabContent
import com.garulf.overwatch.ui.art.rememberArtGlow
import com.garulf.overwatch.ui.capsuleFocus
import com.garulf.overwatch.ui.consumeLeft
import com.garulf.overwatch.ui.gridMetrics
import com.garulf.overwatch.ui.libraryBackground
import com.garulf.overwatch.ui.isFirstColumn
import com.garulf.overwatch.apps.canMovePinned
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.ui.footer.BrowseFooterHints
import com.garulf.overwatch.ui.footer.FooterButton
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.FooterScreenHints
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors

private const val TILE_FOCUS_ATTEMPTS = 20
private val LaunchHint = FooterHint.ok("Launch")
private val OptionsHint = FooterHint(FooterButton.HoldOk, "Options")
private val TILE_STYLE = BannerArtStyle(iconSize = 36.dp, labelSize = 11.sp, padding = 10.dp, gap = 8.dp)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun AppsScreen(viewModel: AppsViewModel, imageLoader: ImageLoader, overlayOpen: Boolean, onOpenMenu: () -> Unit) {
    val apps by viewModel.apps.collectAsStateWithLifecycle()
    val order by viewModel.order.collectAsStateWithLifecycle()
    val pinned by viewModel.pinned.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    var menuTarget by remember { mutableStateOf<LaunchableApp?>(null) }
    var focusedIndex by rememberSaveable { mutableIntStateOf(0) }
    val tileFocus = remember { FocusRequester() }
    val pillFocus = remember { FocusRequester() }
    var tileFocusPlaced by remember { mutableStateOf(false) }
    var screenHasFocus by remember { mutableStateOf(false) }
    val overlayOpenNow by rememberUpdatedState(overlayOpen)
    val appList = apps
    val hasTiles by rememberUpdatedState(!appList.isNullOrEmpty())

    LaunchedEffect(menuTarget == null, appList?.size) {
        if (menuTarget != null || appList.isNullOrEmpty()) return@LaunchedEffect
        repeat(TILE_FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if (overlayOpenNow || screenHasFocus && tileFocusPlaced) return@LaunchedEffect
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
                    pillModifier = { if (it == order) Modifier.focusRequester(pillFocus) else Modifier },
                )
                if (appList != null) {
                    val selected = focusedIndex.coerceIn(0, (appList.size - 1).coerceAtLeast(0))
                    TabContent(
                        state = OrderedApps(order, appList),
                        key = { it.order },
                        order = { it.ordinal },
                        modifier = Modifier.fillMaxSize(),
                    ) { tab, active ->
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(grid.columns),
                            contentPadding = PaddingValues(start = LIBRARY_EDGE, end = LIBRARY_EDGE, top = LIBRARY_GRID_TOP, bottom = LIBRARY_GRID_BOTTOM),
                            horizontalArrangement = Arrangement.spacedBy(grid.horizontalGap),
                            verticalArrangement = Arrangement.spacedBy(grid.verticalGap),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            itemsIndexed(tab.apps, key = { _, app -> app.packageName }) { index, app ->
                                AppTile(
                                    app = app,
                                    imageLoader = imageLoader,
                                    onClick = { viewModel.launch(app) },
                                    onLongClick = { menuTarget = app },
                                    onOpenMenu = onOpenMenu.takeIf { isFirstColumn(index, grid.columns) },
                                    onFocused = { focusedIndex = index },
                                    modifier = Modifier
                                        .footerHints(LaunchHint, OptionsHint)
                                        .then(if (active && index == selected) Modifier.focusRequester(tileFocus) else Modifier)
                                        .then(if (index < grid.columns) Modifier.focusProperties { up = pillFocus } else Modifier),
                                )
                            }
                        }
                    }
                }
            }
            MessageBar(message, Modifier.align(Alignment.BottomEnd))
        }

        menuTarget?.let { app ->
            AppActionsMenu(
                app = app,
                pinned = app.packageName in pinned,
                onTogglePin = { viewModel.togglePin(app) },
                canMoveLeft = canMovePinned(pinned, app.packageName, -1),
                canMoveRight = canMovePinned(pinned, app.packageName, 1),
                onMoveLeft = { viewModel.move(app, -1) },
                onMoveRight = { viewModel.move(app, 1) },
                onHide = { viewModel.hide(app) },
                onDismiss = { menuTarget = null },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppTile(
    app: LaunchableApp,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onOpenMenu: (() -> Unit)?,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val glow = rememberArtGlow(app.artKey(ArtKind.BANNER), imageLoader, OverwatchColors.Pill, focused && !LocalLowEffects.current)
    BannerArt(
        app = app,
        tint = OverwatchColors.Pill,
        imageLoader = imageLoader,
        style = TILE_STYLE,
        modifier = modifier
            .aspectRatio(16f / 9f)
            .capsuleFocus(focused, glow)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .onPreviewKeyEvent { event -> consumeLeft(event, onOpenMenu) }
            .clip(RectangleShape)
            .combinedClickable(interactionSource = null, indication = null, onClick = onClick, onLongClick = onLongClick),
    )
}

private data class OrderedApps(val order: AppOrder, val apps: List<LaunchableApp>)

private fun orderLabel(order: AppOrder): String = when (order) {
    AppOrder.A_TO_Z -> "A to Z"
    AppOrder.MOST_USED -> "Most used"
}
