package com.garulf.overwatch.shell

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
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
    home: @Composable () -> Unit,
    apps: @Composable () -> Unit,
    settings: @Composable () -> Unit,
    quickAccess: @Composable (QuickTab) -> Unit,
    search: @Composable () -> Unit,
    power: @Composable () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lowEffects by viewModel.lowEffects.collectAsStateWithLifecycle()
    val menuOpen = state.overlay == Overlay.Menu
    val contentFocus = remember { FocusRequester() }

    LaunchedEffect(state.overlay == null, state.section) {
        if (state.overlay == null) runCatching { contentFocus.requestFocus() }
    }

    Box(Modifier.fillMaxSize().background(OverwatchColors.Background)) {
        Box(
            Modifier
                .fillMaxSize()
                .then(if (menuOpen && !lowEffects) Modifier.blur(12.dp) else Modifier)
                .focusRequester(contentFocus)
                .focusGroup(),
        ) {
            SectionContent(state.section, home, apps, settings)
        }
        if (menuOpen) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = MENU_SCRIM_ALPHA)))
        }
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
        when (val overlay = state.overlay) {
            is Overlay.QuickAccess -> quickAccess(overlay.tab)
            Overlay.Search -> search()
            Overlay.PowerMenu -> power()
            Overlay.Menu, null -> Unit
        }
    }
}

@Composable
private fun SectionContent(
    section: Section,
    home: @Composable () -> Unit,
    apps: @Composable () -> Unit,
    settings: @Composable () -> Unit,
) {
    when (section) {
        Section.HOME -> home()
        Section.APPS -> apps()
        Section.SETTINGS -> settings()
        Section.GAMES -> ComingLater("Games", "Your Steam games show up here once Steam is connected.")
        Section.MOVIES -> ComingLater("Movies", "Shows up here once Plex is connected.")
        Section.TV_SHOWS -> ComingLater("TV Shows", "Shows up here once Plex is connected.")
        Section.YOUTUBE -> ComingLater("YouTube", "New uploads from your channels show up here once YouTube is set up.")
        Section.HOUSEHOLD -> ComingLater(
            "Household",
            "See what everyone is watching or playing once Plex and Steam are connected.",
        )
    }
}
