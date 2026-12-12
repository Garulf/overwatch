package com.garulf.overwatch.games.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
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
import com.garulf.overwatch.ui.pageBackground
import com.garulf.overwatch.ui.InfoItem
import com.garulf.overwatch.ui.PageHero
import androidx.compose.foundation.layout.height
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.LIBRARY_CAPSULE_WIDTH
import com.garulf.overwatch.ui.PageBody
import com.garulf.overwatch.ui.PageRow
import com.garulf.overwatch.ui.SummaryAndDetails
import com.garulf.overwatch.ui.rememberPageRestore
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.games.play.GAME_CHOICES_TITLE
import com.garulf.overwatch.ui.split.SplitModalState
import com.garulf.overwatch.ui.split.PlayBar
import com.garulf.overwatch.ui.split.SplitModalLayer
import com.garulf.overwatch.ui.split.rememberSplitModalState
import java.time.Instant
import java.time.ZoneId

private class GameArt(val hero: Any?, val logo: Any?)

private fun gameArt(entry: GameEntry, hostId: String?): GameArt = when {
    entry.artAppId != null -> GameArt(SteamArt(entry.artAppId, SteamArtKind.HERO), SteamArt(entry.artAppId, SteamArtKind.LOGO))
    entry.hostApp != null && hostId != null -> GameArt(HostAppArt(hostId, entry.hostApp.appId), null)
    else -> GameArt(null, null)
}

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

    Box(Modifier.fillMaxSize().pageBackground()) {
        if (entry != null) {
            val art = remember(entry.key, state.hostId) { gameArt(entry, state.hostId) }
            val hostId = state.hostId
            val sections = remember(state.sections, hostId, imageLoader) { state.sections.map { it.toPageRow(hostId, imageLoader, onOpenPage) } }
            val rows = remember(state.store, state.tagNames) { gameDetailRows(state.store, state.tagNames) }
            PageBody(sections, playFocus, restore, backEnabled = !state.waking && !state.showProperties) { heroHeight ->
                Column {
                    PageHero(
                        art = art.hero,
                        logo = art.logo,
                        title = entry.title,
                        kicker = null,
                        imageLoader = imageLoader,
                        modifier = Modifier.height(heroHeight),
                    )
                    Bar(state, entry, viewModel, playFocus, modals, now)
                    SummaryAndDetails(state.store?.description, null, rows)
                }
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

private fun GameSection.toPageRow(hostId: String?, imageLoader: ImageLoader, onOpenPage: (Page) -> Unit) = PageRow(
    key = key,
    title = title,
    items = entries,
    itemKey = { it.key },
    tile = { game, modifier, onClick ->
        GameCard(game, LIBRARY_CAPSULE_WIDTH, hostId, imageLoader, onClick = onClick, onFocused = {}, modifier = modifier)
    },
    onOpen = { onOpenPage(Page.Game(it.key)) },
)

@Composable
private fun Bar(state: GameUiState, entry: GameEntry, viewModel: GameViewModel, playFocus: FocusRequester, modals: SplitModalState, now: () -> Instant) {
    val model = state.model
    PlayBar(model?.ui, model?.how, viewModel::play, modals, playFocus) {
        val game = entry.steam
        InfoItem("LAST PLAYED", lastPlayedStat(game, now(), ZoneId.systemDefault()))
        InfoItem("PLAY TIME", game?.playtimeForeverMin?.let(::formatPlayTime))
        InfoItem("GAMING PC", gamingPcStat(state.host))
    }
}
