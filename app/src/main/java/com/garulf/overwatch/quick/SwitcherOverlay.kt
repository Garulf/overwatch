package com.garulf.overwatch.quick

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.garulf.overwatch.AppContainer
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.isNativeGame
import com.garulf.overwatch.home.HomeViewModel
import com.garulf.overwatch.home.SwitcherPanel
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.SettingsLocks
import com.garulf.overwatch.settings.settingsAccess
import com.garulf.overwatch.shelf.GameShelfEntry
import com.garulf.overwatch.shelf.ShelfEntry
import com.garulf.overwatch.shelf.ShelfItem
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.requestFocusIfAttached

internal sealed interface SwitcherPick {
    data class Launch(val app: LaunchableApp) : SwitcherPick
    data class Open(val page: Page) : SwitcherPick
}

/** Matches Home: Android and Steam games open their page in Overwatch, other apps launch straight from the overlay. */
internal fun switcherPick(item: ShelfItem): SwitcherPick? = when (item) {
    is ShelfEntry -> if (item.app.isNativeGame()) SwitcherPick.Open(Page.AndroidGame(item.app.packageName)) else SwitcherPick.Launch(item.app)
    is GameShelfEntry -> SwitcherPick.Open(Page.Game(item.entry.key))
    else -> null
}

/** The recent apps switcher drawn over another app, so that app keeps running until something is picked. */
@Composable
internal fun SwitcherOverlayContent(
    container: AppContainer,
    pick: (ProfileId, ShelfItem) -> Unit,
    openPage: (Page) -> Unit,
    onClose: () -> Unit,
) = OverlayFrame(container, onClose, scrimAlpha = 0f) { active, profiles ->
    val locks by container.settingsStore.locks.collectAsStateWithLifecycle(SettingsLocks())
    val access = settingsAccess(active, profiles, locks)
    val home: HomeViewModel = viewModel(key = "switcher:${active.value}", factory = container.homeViewModelFactory(active, openPage))
    val fallback = remember { FocusRequester() }
    var holdsFocus by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().onFocusChanged { holdsFocus = it.hasFocus }.focusRequester(fallback).focusable()) {
        SwitcherPanel(home, container.imageLoader, access, onClose) { pick(active, it) }
    }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        if (!holdsFocus) fallback.requestFocusIfAttached()
    }
}
