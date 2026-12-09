package com.garulf.overwatch.apps.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.home.BannerArt
import com.garulf.overwatch.home.BannerArtStyle
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.home.focusRing
import com.garulf.overwatch.apps.canMovePinned
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors

private const val COLUMNS = 6
private const val TILE_FOCUS_ATTEMPTS = 20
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

    Box(
        Modifier
            .fillMaxSize()
            .onFocusChanged { screenHasFocus = it.hasFocus }
            .focusRestorer { if (hasTiles) tileFocus else FocusRequester.Default }
            .focusGroup(),
    ) {
        Text(
            text = "Apps",
            color = OverwatchColors.Text,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 27.dp, top = 28.dp),
        )
        OrderToggle(
            order = order,
            onChoose = viewModel::setOrder,
            onOpenMenu = onOpenMenu,
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 27.dp, top = 24.dp),
        )
        if (appList != null) {
            val selected = focusedIndex.coerceIn(0, (appList.size - 1).coerceAtLeast(0))
            LazyVerticalGrid(
                columns = GridCells.Fixed(COLUMNS),
                contentPadding = PaddingValues(start = 27.dp, end = 27.dp, top = 12.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize().padding(top = 60.dp),
            ) {
                itemsIndexed(appList, key = { _, app -> app.packageName }) { index, app ->
                    AppTile(
                        app = app,
                        imageLoader = imageLoader,
                        onClick = { viewModel.launch(app) },
                        onLongClick = { menuTarget = app },
                        onOpenMenu = onOpenMenu.takeIf { index % COLUMNS == 0 },
                        onFocused = { focusedIndex = index },
                        modifier = if (index == selected) Modifier.focusRequester(tileFocus) else Modifier,
                    )
                }
            }
        }
        MessageBar(message, Modifier.align(Alignment.BottomCenter))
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
    BannerArt(
        app = app,
        tint = OverwatchColors.Pill,
        imageLoader = imageLoader,
        style = TILE_STYLE,
        modifier = modifier
            .aspectRatio(16f / 9f)
            .focusRing(focused)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .onPreviewKeyEvent { event ->
                val opensMenu = onOpenMenu != null && event.key == Key.DirectionLeft
                if (opensMenu && event.type == KeyEventType.KeyDown) onOpenMenu()
                opensMenu
            }
            .clip(RectangleShape)
            .combinedClickable(interactionSource = null, indication = null, onClick = onClick, onLongClick = onLongClick),
    )
}

@Composable
private fun OrderToggle(order: AppOrder, onChoose: (AppOrder) -> Unit, onOpenMenu: () -> Unit, modifier: Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OrderPill("A to Z", order == AppOrder.A_TO_Z, { onChoose(AppOrder.A_TO_Z) }, onLeft = onOpenMenu)
        OrderPill("Most used", order == AppOrder.MOST_USED, { onChoose(AppOrder.MOST_USED) })
    }
}

@Composable
private fun OrderPill(label: String, selected: Boolean, onClick: () -> Unit, onLeft: (() -> Unit)? = null) {
    var focused by remember { mutableStateOf(false) }
    val background = when {
        focused -> OverwatchColors.Text
        selected -> OverwatchColors.Accent
        else -> OverwatchColors.Pill
    }
    Text(
        text = label,
        color = if (focused) OverwatchColors.Background else OverwatchColors.Text,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .background(background, RoundedCornerShape(50))
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                val opensMenu = onLeft != null && event.key == Key.DirectionLeft
                if (opensMenu && event.type == KeyEventType.KeyDown) onLeft()
                opensMenu
            }
            .combinedClickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    )
}
