package com.garulf.overwatch.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.SnapEasing

private const val MENU_SLIDE_MS = 220
private const val MENU_SCRIM_ALPHA = 0.55f

@Composable
fun ShellScreen(
    viewModel: ShellViewModel,
    home: @Composable (overlayOpen: Boolean) -> Unit,
    apps: @Composable (overlayOpen: Boolean) -> Unit,
    settings: @Composable (onOpenMenu: () -> Unit) -> Unit,
    quickAccess: @Composable (QuickTab) -> Unit,
    search: @Composable () -> Unit,
    power: @Composable () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lowEffects by viewModel.lowEffects.collectAsStateWithLifecycle()
    val menuOpen = state.overlay == Overlay.Menu
    val overlayOpen = state.overlay != null
    val contentFocus = remember { FocusRequester() }
    val overlayFocus = remember { FocusRequester() }
    val openMenu = { viewModel.dispatch(ShellEvent.OpenMenu) }
    val scrimAlpha by animateFloatAsState(
        targetValue = if (menuOpen) MENU_SCRIM_ALPHA else 0f,
        animationSpec = tween(MENU_SLIDE_MS, easing = SnapEasing),
        label = "menuScrim",
    )

    LaunchedEffect(overlayOpen, state.section) {
        if (!overlayOpen) contentFocus.requestFocusIfAttached()
    }

    LaunchedEffect(state.overlay) {
        if (state.overlay.hasOwnFocusContainer()) {
            withFrameNanos {}
            overlayFocus.requestFocusIfAttached()
        }
    }

    Box(Modifier.fillMaxSize().background(OverwatchColors.Background)) {
        Box(
            Modifier
                .fillMaxSize()
                .then(if (menuOpen && !lowEffects) Modifier.blur(12.dp) else Modifier)
                .focusRequester(contentFocus)
                .focusProperties { onEnter = { if (overlayOpen) cancelFocusChange() } }
                .focusGroup(),
        ) {
            SectionContent(state.section, overlayOpen, openMenu, home, apps, settings)
        }
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = scrimAlpha) })
        AnimatedVisibility(
            visible = menuOpen,
            enter = slideInHorizontally(tween(MENU_SLIDE_MS, easing = SnapEasing)) { -it },
            exit = slideOutHorizontally(tween(MENU_SLIDE_MS, easing = SnapEasing)) { -it },
            modifier = Modifier.align(Alignment.CenterStart),
        ) {
            SideMenu(
                current = state.section.toMenuItem(),
                onChoose = { viewModel.dispatch(ShellEvent.Choose(it)) },
                onClose = { viewModel.dispatch(ShellEvent.Back) },
            )
        }
        if (state.overlay.hasOwnFocusContainer()) {
            Box(Modifier.fillMaxSize().focusRequester(overlayFocus).focusGroup()) {
                when (val overlay = state.overlay) {
                    is Overlay.QuickAccess -> quickAccess(overlay.tab)
                    Overlay.Search -> search()
                    Overlay.PowerMenu -> power()
                    Overlay.Menu, null -> Unit
                }
            }
        }
    }
}

private fun Overlay?.hasOwnFocusContainer() = this != null && this != Overlay.Menu

@Composable
private fun SectionContent(
    section: Section,
    overlayOpen: Boolean,
    openMenu: () -> Unit,
    home: @Composable (overlayOpen: Boolean) -> Unit,
    apps: @Composable (overlayOpen: Boolean) -> Unit,
    settings: @Composable (onOpenMenu: () -> Unit) -> Unit,
) {
    when (section) {
        Section.HOME -> home(overlayOpen)
        Section.APPS -> apps(overlayOpen)
        Section.SETTINGS -> settings(openMenu)
        Section.GAMES -> ComingLater("Games", "Your Steam games show up here once Steam is connected.", openMenu)
        Section.MOVIES -> ComingLater("Movies", "Shows up here once Plex is connected.", openMenu)
        Section.TV_SHOWS -> ComingLater("TV Shows", "Shows up here once Plex is connected.", openMenu)
        Section.YOUTUBE -> ComingLater(
            "YouTube",
            "New uploads from your channels show up here once YouTube is set up.",
            openMenu,
        )
        Section.HOUSEHOLD -> ComingLater(
            "Household",
            "See what everyone is watching or playing once Plex and Steam are connected.",
            openMenu,
        )
    }
}

private fun FocusRequester.requestFocusIfAttached() {
    try {
        requestFocus()
    } catch (_: IllegalStateException) {
    }
}
