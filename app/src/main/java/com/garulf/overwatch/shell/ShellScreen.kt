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
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.SnapEasing
import com.garulf.overwatch.ui.requestFocusIfAttached

private const val MENU_SLIDE_MS = 220
private const val MENU_SCRIM_ALPHA = 0.65f

@Composable
fun ShellScreen(
    viewModel: ShellViewModel,
    home: @Composable (overlayOpen: Boolean) -> Unit,
    apps: @Composable (overlayOpen: Boolean) -> Unit,
    settings: @Composable (onOpenMenu: () -> Unit) -> Unit,
    quickAccess: @Composable (QuickTab) -> Unit,
    search: @Composable () -> Unit,
    power: @Composable () -> Unit,
    page: @Composable (Page) -> Unit = {},
    library: @Composable (kind: PlexKind, overlayOpen: Boolean) -> Unit = { _, _ -> },
    games: @Composable (overlayOpen: Boolean) -> Unit = {},
    youtube: @Composable (overlayOpen: Boolean) -> Unit = {},
    pickerOpen: Boolean = false,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val menuOpen = state.overlay == Overlay.Menu
    val overlayOpen = state.overlay != null || pickerOpen
    val contentFocus = remember { FocusRequester() }
    val overlayFocus = remember { FocusRequester() }
    val stateHolder = rememberSaveableStateHolder()
    val openMenu = { viewModel.dispatch(ShellEvent.OpenMenu) }
    val scrimAlpha by animateFloatAsState(
        targetValue = if (menuOpen) MENU_SCRIM_ALPHA else 0f,
        animationSpec = tween(MENU_SLIDE_MS, easing = SnapEasing),
        label = "menuScrim",
    )

    val savedPageKeys = remember { HashSet<String>() }
    LaunchedEffect(state.pages) {
        val open = state.pages.mapIndexed { index, page -> "$index:$page" }.toSet()
        (savedPageKeys - open).forEach(stateHolder::removeState)
        savedPageKeys.clear()
        savedPageKeys.addAll(open)
    }

    LaunchedEffect(overlayOpen, state.section, state.pages.size) {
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
                .focusRequester(contentFocus)
                .focusProperties { onEnter = { if (overlayOpen) cancelFocusChange() } }
                .focusGroup(),
        ) {
            val topPage = state.pages.lastOrNull()
            val pageKeys = state.pages.mapIndexed { index, page -> "$index:$page" }
            if (topPage == null) {
                stateHolder.SaveableStateProvider(state.section.name) {
                    SectionContent(state.section, overlayOpen, openMenu, home, apps, settings, library, games, youtube)
                }
            } else {
                stateHolder.SaveableStateProvider(pageKeys.last()) { page(topPage) }
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = scrimAlpha
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .background(Color.Black),
        )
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
    library: @Composable (kind: PlexKind, overlayOpen: Boolean) -> Unit,
    games: @Composable (overlayOpen: Boolean) -> Unit,
    youtube: @Composable (overlayOpen: Boolean) -> Unit,
) {
    when (section) {
        Section.HOME -> home(overlayOpen)
        Section.APPS -> apps(overlayOpen)
        Section.SETTINGS -> settings(openMenu)
        Section.GAMES -> games(overlayOpen)
        Section.MOVIES -> library(PlexKind.MOVIE, overlayOpen)
        Section.TV_SHOWS -> library(PlexKind.SHOW, overlayOpen)
        Section.YOUTUBE -> youtube(overlayOpen)
        Section.HOUSEHOLD -> ComingLater(
            "Household",
            "See what everyone is watching or playing once Plex and Steam are connected.",
            openMenu,
        )
    }
}
