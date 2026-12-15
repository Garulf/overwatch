package com.garulf.overwatch.games.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.apps.ArtKind
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.NativeGame
import com.garulf.overwatch.games.gridArt
import com.garulf.overwatch.games.play.GAME_CHOICES_TITLE
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.ui.InfoItem
import com.garulf.overwatch.ui.LocalProfilePickerOpen
import com.garulf.overwatch.ui.PageBody
import com.garulf.overwatch.ui.PageHero
import com.garulf.overwatch.ui.formatStatDate
import com.garulf.overwatch.ui.pageBackground
import com.garulf.overwatch.ui.rememberPageRestore
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.split.PlayBar
import com.garulf.overwatch.ui.split.SplitModalLayer
import com.garulf.overwatch.ui.split.rememberSplitModalState
import java.time.Instant
import java.time.ZoneId

@Composable
fun AndroidGamePage(
    viewModel: AndroidGameViewModel,
    imageLoader: ImageLoader,
    now: () -> Instant = Instant::now,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val restore = rememberPageRestore()
    val playFocus = remember { FocusRequester() }
    val modals = rememberSplitModalState()
    val pickerOpen = LocalProfilePickerOpen.current
    val game = state.game
    val button = state.button
    LaunchedEffect(pickerOpen) { if (pickerOpen) viewModel.closeProperties() }
    LaunchedEffect(button != null, state.showProperties) {
        if (button != null && !state.showProperties && !restore.pending) playFocus.requestFocusIfAttached()
    }

    Box(Modifier.fillMaxSize().pageBackground()) {
        if (game != null) {
            PageBody(emptyList(), playFocus, restore) { heroModifier ->
                AndroidGameHero(game, imageLoader, heroModifier)
                PlayBar(button, ANDROID_GAME_HOW, viewModel::play, modals, playFocus) {
                    InfoItem("LAST PLAYED", formatStatDate(game.lastPlayedAt, now(), ZoneId.systemDefault()))
                }
            }
        }
        if (game == null && state.message != null) {
            Text(state.message.orEmpty(), color = Color.White, fontSize = 14.sp, modifier = Modifier.align(Alignment.Center))
        } else {
            MessageBar(state.message, Modifier.align(Alignment.BottomEnd))
        }
        if (state.showProperties && game != null && !pickerOpen) {
            val rows = remember(game) { androidGamePropertyRows(game, now(), ZoneId.systemDefault()) }
            PropertiesPanel(rows, onClose = viewModel::closeProperties, modifier = Modifier.zIndex(2f))
        }
        SplitModalLayer(button, GAME_CHOICES_TITLE, game?.title, modals, onPick = { viewModel.play() }, onAction = viewModel::runAction)
    }
}

@Composable
internal fun AndroidGameHero(game: NativeGame, imageLoader: ImageLoader, modifier: Modifier) {
    val banner = game.app.artKey(ArtKind.BANNER)
    val custom = LocalArtwork.current[game.key]
    PageHero(
        preferredArt = custom?.get(GridKind.HERO),
        preferredLogo = custom?.get(GridKind.LOGO),
        art = game.gridArt(GridKind.HERO),
        logo = game.gridArt(GridKind.LOGO),
        fallbackLogo = banner,
        title = game.title,
        kicker = null,
        imageLoader = imageLoader,
        modifier = modifier.background(DefaultGameBackground),
    )
}
