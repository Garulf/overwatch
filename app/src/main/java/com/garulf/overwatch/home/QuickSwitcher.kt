package com.garulf.overwatch.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.settings.ui.SettingsOverlay
import com.garulf.overwatch.shelf.*
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors

internal fun switcherItems(state: HomeUiState) = (state.shelf.orEmpty() + state.visibleApps)
    .filter { (it is ShelfEntry || it is GameShelfEntry) && it.lastUsedAt != null }
    .distinctBy { it.itemKey }.sortedByDescending { it.lastUsedAt }.take(12)

@Composable
internal fun QuickSwitcher(home: HomeViewModel, loader: ImageLoader, close: () -> Unit) {
    SettingsOverlay(onDismiss = close) {
        SwitcherPanel(home, loader) { item ->
            close()
            home.open(item)
        }
    }
}

/** The recent apps and games row, shared by the switcher inside Overwatch and the one drawn over other apps. */
@Composable
internal fun SwitcherPanel(home: HomeViewModel, loader: ImageLoader, pick: (ShelfItem) -> Unit) {
    val state by home.state.collectAsStateWithLifecycle()
    val host by home.hostId.collectAsStateWithLifecycle()
    val items = remember(state) { switcherItems(state) }
    val first = remember { FocusRequester() }
    Box(Modifier.fillMaxSize().background(OverwatchColors.Background.copy(alpha = .88f)), contentAlignment = Alignment.Center) {
        Column(Modifier.fillMaxWidth().background(OverwatchColors.Deep).padding(vertical = 24.dp)) {
            val title = when {
                state.shelf == null -> "Loading recent apps…"
                items.isEmpty() -> "No recent apps or games"
                else -> "Switch apps and games"
            }
            Text(title, color = OverwatchColors.Text, fontSize = 20.sp, modifier = Modifier.padding(start = 36.dp))
            LazyRow(contentPadding = PaddingValues(36.dp, 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                itemsIndexed(items, key = { _, item -> item.itemKey }) { index, item ->
                    var focused by remember { mutableStateOf(false) }
                    val modifier = (if (index == 0) Modifier.focusRequester(first) else Modifier)
                        .onFocusChanged { focused = it.hasFocus }
                    val style = CapsuleStyle(160.dp, 90.dp, true, focused, LocalAccent.current)
                    val launch = { pick(item) }
                    Column(Modifier.width(160.dp)) {
                        when (item) {
                            is ShelfEntry -> AppCapsule(item.app, style, loader, launch, modifier)
                            is GameShelfEntry -> GameCapsule(item.entry, host.orEmpty(), style, loader, launch, modifier)
                            else -> Unit
                        }
                        val label = if (item is ShelfEntry) item.app.label else (item as GameShelfEntry).entry.title
                        Text(label, color = if (focused) LocalAccent.current else OverwatchColors.Soft,
                            maxLines = 1, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        }
    }
    LaunchedEffect(items.isNotEmpty()) {
        if (items.isNotEmpty()) {
            withFrameNanos {}
            first.requestFocusIfAttached()
        }
    }
}
