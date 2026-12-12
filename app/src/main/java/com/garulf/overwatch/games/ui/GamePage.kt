package com.garulf.overwatch.games.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.play.GAME_CHOICES_TITLE
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.ui.HERO_FRACTION
import com.garulf.overwatch.ui.InfoItem
import com.garulf.overwatch.ui.LocalProfilePickerOpen
import com.garulf.overwatch.ui.PAGE_EDGE
import com.garulf.overwatch.ui.PageHero
import com.garulf.overwatch.ui.formatStatDate
import com.garulf.overwatch.ui.pageBackground
import com.garulf.overwatch.ui.rememberPageRestore
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.split.PlayBar
import com.garulf.overwatch.ui.split.SplitModalLayer
import com.garulf.overwatch.ui.split.SplitModalState
import com.garulf.overwatch.ui.split.rememberSplitModalState
import com.garulf.overwatch.ui.theme.OverwatchColors
import java.time.Instant
import java.time.ZoneId

@Composable
fun GamePage(
    viewModel: GameViewModel,
    imageLoader: ImageLoader,
    onOpenPage: (Page) -> Unit = {},
    now: () -> Instant = Instant::now,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val restore = rememberPageRestore()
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
        if (state.model != null && !state.showProperties && !restore.pending) playFocus.requestFocusIfAttached()
    }

    BoxWithConstraints(Modifier.fillMaxSize().pageBackground()) {
        if (entry != null) {
            val hostId = state.hostId
            val heroModifier = Modifier.height(maxHeight * HERO_FRACTION)
            val currentTime = now()
            GameTabs(state, entry, imageLoader, modals.mainFocus, restore, onOpenPage, currentTime, maxHeight) {
                val appId = entry.artAppId
                if (appId == null && entry.hostApp != null) {
                    HostHero(entry, hostId.orEmpty(), imageLoader, heroModifier)
                } else {
                    PageHero(
                        art = remember(appId) { appId?.let { SteamArt(it, SteamArtKind.HERO) } },
                        logo = remember(appId) { appId?.let { SteamArt(it, SteamArtKind.LOGO) } },
                        title = entry.title,
                        kicker = null,
                        imageLoader = imageLoader,
                        modifier = heroModifier,
                    )
                }
                Bar(state, entry, viewModel, playFocus, modals, currentTime)
            }
        }
        if (entry == null && state.message != null) {
            Text(state.message.orEmpty(), color = Color.White, fontSize = 14.sp, modifier = Modifier.align(Alignment.Center))
        } else {
            MessageBar(state.message, Modifier.align(Alignment.BottomEnd))
        }
        if (state.showProperties && entry != null && !pickerOpen) {
            val rows = remember(entry) { propertyRows(entry) }
            val steamArt = remember(entry) { steamArtField(entry, viewModel::pinSteamApp) }
            PropertiesPanel(rows, onClose = viewModel::closeProperties, modifier = Modifier.zIndex(2f), steamArt = steamArt)
        }
        SplitModalLayer(state.model?.ui, GAME_CHOICES_TITLE, entry?.title, modals, onPick = viewModel::pick, onAction = viewModel::runAction)
    }
}

private val HostShade = Brush.horizontalGradient(listOf(OverwatchColors.Deep, Color.Transparent))

@Composable
private fun HostHero(entry: GameEntry, hostId: String, imageLoader: ImageLoader, modifier: Modifier) {
    Box(modifier.fillMaxWidth()) {
        HostPortrait(
            entry, hostId, imageLoader,
            Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.34f).fillMaxHeight().padding(vertical = 16.dp),
        )
        Box(Modifier.fillMaxSize().background(HostShade))
        Column(Modifier.align(Alignment.CenterStart).fillMaxWidth(0.66f).padding(start = PAGE_EDGE)) {
            Text("MOONLIGHT", color = OverwatchColors.AccentLight, fontSize = 12.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold)
            Text(
                entry.title,
                color = Color.White,
                fontSize = 44.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Bar(state: GameUiState, entry: GameEntry, viewModel: GameViewModel, playFocus: FocusRequester, modals: SplitModalState, now: Instant) {
    val model = state.model
    PlayBar(model?.ui, model?.how, viewModel::play, modals, playFocus) {
        val game = entry.steam
        InfoItem("LAST PLAYED", lastPlayedStat(game, now, ZoneId.systemDefault()))
        InfoItem("PLAY TIME", game?.playtimeForeverMin?.let(::formatPlayTime))
        if (game == null && state.lastLaunch != null) {
            InfoItem("LAST LAUNCH", formatStatDate(state.lastLaunch.lastLaunchedAt, now, ZoneId.systemDefault()))
        }
        InfoItem("GAMING PC", gamingPcStat(state.host))
    }
}
