package com.garulf.overwatch.home

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.ui.MoonlightBadge
import com.garulf.overwatch.games.ui.WideGameArt
import com.garulf.overwatch.quick.SettingsIntents
import com.garulf.overwatch.quick.startFirstAvailable
import com.garulf.overwatch.settings.SettingsAccess
import com.garulf.overwatch.settings.SettingsArea
import com.garulf.overwatch.settings.ui.SettingsOverlay
import com.garulf.overwatch.shelf.*
import com.garulf.overwatch.ui.footer.FooterBar
import com.garulf.overwatch.ui.footer.FooterButton
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors

internal fun switcherItems(state: HomeUiState) = (state.shelf.orEmpty() + state.visibleApps)
    .filter { (it is ShelfEntry || it is GameShelfEntry) && it.lastUsedAt != null }
    .distinctBy { it.itemKey }.sortedByDescending { it.lastUsedAt }.take(12)

@Composable
internal fun QuickSwitcher(home: HomeViewModel, loader: ImageLoader, access: SettingsAccess, close: () -> Unit) {
    SettingsOverlay(onDismiss = close) {
        SwitcherPanel(home, loader, access, close) { item ->
            close()
            home.open(item)
        }
    }
}

/** The recent apps and games row, shared by the switcher inside Overwatch and the one drawn over other apps. */
@Composable
internal fun SwitcherPanel(
    home: HomeViewModel,
    loader: ImageLoader,
    access: SettingsAccess,
    close: () -> Unit,
    pick: (ShelfItem) -> Unit,
) {
    val state by home.state.collectAsStateWithLifecycle()
    SwitcherContent(state, loader, access, close, pick)
}

private const val FORCE_STOP = "Force stop…"

@Composable
internal fun SwitcherContent(
    state: HomeUiState,
    loader: ImageLoader,
    access: SettingsAccess,
    close: () -> Unit,
    pick: (ShelfItem) -> Unit,
) {
    val context = LocalContext.current
    val items = remember(state) { switcherItems(state) }
    val first = remember { FocusRequester() }
    var focusedKey by remember { mutableStateOf<String?>(null) }
    fun stopTarget(item: ShelfItem?) = (item as? ShelfEntry)?.app?.takeIf { access.canChange(SettingsArea.DEVICE) }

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
                    val focused = focusedKey == item.itemKey
                    val modifier = (if (index == 0) Modifier.focusRequester(first) else Modifier)
                        .onFocusChanged { if (it.hasFocus) focusedKey = item.itemKey }
                    val style = CapsuleStyle(160.dp, 90.dp, true, focused, LocalAccent.current)
                    val target = stopTarget(item)
                    val clicks = Modifier.combinedClickable(
                        interactionSource = null,
                        indication = null,
                        onClick = { pick(item) },
                        onLongClickLabel = target?.let { FORCE_STOP },
                        onLongClick = target?.let { { context.openAppDetails(it, close) } },
                    )
                    Column(Modifier.width(160.dp)) {
                        CapsuleSurface(style, modifier, clicks) {
                            when (item) {
                                is ShelfEntry -> HeroAppArt(item.app, style.tint, loader)
                                is GameShelfEntry -> {
                                    WideGameArt(item.entry, loader)
                                    MoonlightBadge(item.entry)
                                }
                                else -> Unit
                            }
                        }
                        val label = if (item is ShelfEntry) item.app.label else (item as GameShelfEntry).entry.title
                        Text(label, color = if (focused) LocalAccent.current else OverwatchColors.Soft,
                            maxLines = 1, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        }
        val selected = items.firstOrNull { it.itemKey == focusedKey }
        val hints = buildList {
            if (stopTarget(selected) != null) add(FooterHint(FooterButton.HoldOk, FORCE_STOP))
            if (selected != null) add(FooterHint.ok("Open"))
            add(FooterHint.back("Close"))
        }
        FooterBar(hints, Modifier.align(Alignment.BottomCenter))
    }
    LaunchedEffect(items.isNotEmpty()) {
        if (items.isNotEmpty()) {
            withFrameNanos {}
            first.requestFocusIfAttached()
        }
    }
}

private fun Context.openAppDetails(app: LaunchableApp, close: () -> Unit) {
    val intent = SettingsIntents.appDetails(app.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (startFirstAvailable(listOf(intent)) { startActivity(it) }) {
        close()
    } else {
        Toast.makeText(this, "Can't open settings for ${app.label}", Toast.LENGTH_SHORT).show()
    }
}
