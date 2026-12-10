package com.garulf.overwatch.games.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.gamestream.HostAppArt
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.ui.LocalProfilePickerOpen
import com.garulf.overwatch.ui.PAGE_EDGE
import com.garulf.overwatch.ui.PageBackground
import com.garulf.overwatch.ui.PageHero
import com.garulf.overwatch.ui.StatColumn
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.split.SPLIT_BUTTON_HEIGHT
import com.garulf.overwatch.games.play.GAME_CHOICES_TITLE
import com.garulf.overwatch.ui.split.GearButton
import com.garulf.overwatch.ui.split.SplitButton
import com.garulf.overwatch.ui.split.SplitModalState
import com.garulf.overwatch.ui.split.SplitModals
import com.garulf.overwatch.ui.split.actionGroups
import com.garulf.overwatch.ui.split.rememberSplitModalState
import com.garulf.overwatch.ui.theme.OverwatchColors
import java.time.Instant
import java.time.ZoneId

private val BAR_TOP_PADDING = 14.dp

private class GameArt(val hero: Any?, val logo: Any?)

private fun gameArt(entry: GameEntry, hostId: String?): GameArt = when {
    entry.steam != null -> GameArt(SteamArt(entry.steam.appId, SteamArtKind.HERO), SteamArt(entry.steam.appId, SteamArtKind.LOGO))
    entry.hostApp != null && hostId != null -> GameArt(HostAppArt(hostId, entry.hostApp.appId), null)
    else -> GameArt(null, null)
}

@Composable
fun GamePage(viewModel: GameViewModel, imageLoader: ImageLoader, now: () -> Instant = Instant::now) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playFocus = remember { FocusRequester() }
    val entry = state.entry
    val modals = rememberSplitModalState()
    val pickerOpen = LocalProfilePickerOpen.current
    LaunchedEffect(pickerOpen) { if (pickerOpen) viewModel.closeProperties() }

    // Registered before the modal's own handler, so an open modal takes Back first.
    BackHandler(enabled = state.showProperties || state.waking) {
        if (state.showProperties) viewModel.closeProperties() else viewModel.cancelWake()
    }
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        onPauseOrDispose { viewModel.onPause() }
    }
    LaunchedEffect(state.model != null, state.showProperties) {
        if (state.model != null && !state.showProperties) playFocus.requestFocusIfAttached()
    }

    Box(Modifier.fillMaxSize().background(OverwatchColors.PageTop)) {
        if (entry != null) {
            val art = remember(entry.key, state.hostId) { gameArt(entry, state.hostId) }
            Column(Modifier.fillMaxSize()) {
                PageHero(art = art.hero, logo = art.logo, title = entry.title, kicker = null, imageLoader = imageLoader)
                Column(Modifier.fillMaxSize().background(PageBackground)) {
                    Bar(state, entry, viewModel, playFocus, modals, now)
                }
            }
        }
        if (entry == null && state.message != null) {
            Text(state.message.orEmpty(), color = Color.White, fontSize = 14.sp, modifier = Modifier.align(Alignment.Center))
        } else {
            MessageBar(state.message, Modifier.align(Alignment.BottomCenter))
        }
        if (state.showProperties && entry != null && !pickerOpen) {
            val rows = remember(entry) { propertyRows(entry) }
            PropertiesPanel(rows, onClose = viewModel::closeProperties, modifier = Modifier.zIndex(2f))
        }
        val model = state.model
        if (entry != null && model != null) {
            Box(Modifier.zIndex(3f)) {
                SplitModals(model.ui, GAME_CHOICES_TITLE, entry.title, modals, onPick = viewModel::pick, onAction = viewModel::runAction)
            }
        }
    }
}

@Composable
private fun Bar(state: GameUiState, entry: GameEntry, viewModel: GameViewModel, playFocus: FocusRequester, modals: SplitModalState, now: () -> Instant) {
    val model = state.model
    Row(
        Modifier
            .zIndex(1f)
            .fillMaxWidth()
            .padding(start = PAGE_EDGE, end = PAGE_EDGE, top = BAR_TOP_PADDING),
        horizontalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        if (model != null) {
            Column {
                SplitButton(
                    ui = model.ui,
                    onPlay = viewModel::play,
                    modals = modals,
                    modifier = Modifier.focusRequester(playFocus),
                )
                Text(model.how, color = OverwatchColors.Muted, fontSize = 8.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
        Row(
            Modifier.height(SPLIT_BUTTON_HEIGHT),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val game = entry.steam
            StatColumn("LAST PLAYED", lastPlayedStat(game, now(), ZoneId.systemDefault()))
            StatColumn("PLAY TIME", game?.playtimeForeverMin?.let(::formatPlayTime))
            StatColumn("GAMING PC", gamingPcStat(state.host))
        }
        if (model != null && model.ui.actionGroups().isNotEmpty()) {
            Spacer(Modifier.weight(1f))
            GearButton(modals, Modifier.height(SPLIT_BUTTON_HEIGHT))
        }
    }
}
