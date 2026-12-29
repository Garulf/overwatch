package com.garulf.overwatch.next.games

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import com.garulf.overwatch.games.LibraryGame
import com.garulf.overwatch.games.play.GameAction
import com.garulf.overwatch.games.play.GameOption
import com.garulf.overwatch.games.ui.AndroidGameAction
import com.garulf.overwatch.games.ui.AndroidGameOption
import com.garulf.overwatch.games.ui.AndroidGameViewModel
import com.garulf.overwatch.games.ui.ExitGameDialog
import com.garulf.overwatch.games.ui.GameViewModel
import com.garulf.overwatch.games.ui.LocalArtwork
import com.garulf.overwatch.games.ui.LocalTileOptions
import com.garulf.overwatch.games.ui.TileItem
import com.garulf.overwatch.games.ui.WakeDialog
import com.garulf.overwatch.games.ui.androidGamePropertyRows
import com.garulf.overwatch.games.ui.propertyRows
import com.garulf.overwatch.games.ui.steamArtField
import com.garulf.overwatch.next.details.DetailScreen
import com.garulf.overwatch.next.details.PlayControls
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.ui.NextScreen
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.LocalProfilePickerOpen
import java.time.Instant
import java.time.ZoneId

@Composable
fun NextGamePage(
    viewModel: GameViewModel,
    imageLoader: ImageLoader,
    sceneLoader: NextSceneLoader,
    onOpenPage: (Page) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        onPauseOrDispose { viewModel.onPause() }
    }
    val entry = state.entry
    val artwork = artworkOf(entry)
    val changeArtwork = artworkChanger(entry)
    val commands = remember(viewModel, changeArtwork) {
        GameCommands<GameOption, GameAction>(viewModel::play, viewModel::pick, viewModel::runAction, viewModel::askStop, changeArtwork)
    }
    val content = remember(state, artwork, commands) {
        val controls = state.model?.let { gameControls(it.ui, commands) } ?: PlayControls()
        gameContent(state, artwork, controls, Instant.now(), ZoneId.systemDefault())
    }
    DetailScreen(content, state.message, imageLoader, sceneLoader, onOpenPage)

    val pickerOpen = LocalProfilePickerOpen.current
    LaunchedEffect(pickerOpen) {
        if (pickerOpen) {
            viewModel.closeProperties()
            viewModel.dismissStop()
            viewModel.cancelWake()
        }
    }
    if (pickerOpen) return
    NextScreen {
        if (state.showProperties && entry != null) {
            val steamArt = remember(entry) { steamArtField(entry, viewModel::pinSteamApp) }
            GamePropertiesDialog(remember(entry) { propertyRows(entry) }, steamArt, viewModel::closeProperties)
        }
        if (state.confirmingStop) ExitGameDialog(onConfirm = viewModel::confirmStop, onCancel = viewModel::dismissStop)
        if (state.waking) WakeDialog(state.hostName, onCancel = viewModel::cancelWake)
    }
}

@Composable
fun NextAndroidGamePage(
    viewModel: AndroidGameViewModel,
    imageLoader: ImageLoader,
    sceneLoader: NextSceneLoader,
    onOpenPage: (Page) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val game = state.game
    val artwork = artworkOf(game)
    val changeArtwork = artworkChanger(game)
    val commands = remember(viewModel, changeArtwork) {
        GameCommands<AndroidGameOption, AndroidGameAction>(
            play = viewModel::play,
            pick = { viewModel.play() },
            act = viewModel::runAction,
            stop = {},
            changeArtwork = changeArtwork,
        )
    }
    val content = remember(state, artwork, commands) {
        val controls = state.button?.let { gameControls(it, commands) } ?: PlayControls()
        androidGameContent(state, artwork, controls, Instant.now(), ZoneId.systemDefault())
    }
    DetailScreen(content, state.message, imageLoader, sceneLoader, onOpenPage)

    val pickerOpen = LocalProfilePickerOpen.current
    LaunchedEffect(pickerOpen) { if (pickerOpen) viewModel.closeProperties() }
    if (state.showProperties && game != null && !pickerOpen) NextScreen {
        val rows = remember(game) { androidGamePropertyRows(game, Instant.now(), ZoneId.systemDefault()) }
        GamePropertiesDialog(rows, steamArt = null, viewModel::closeProperties)
    }
}

@Composable
private fun artworkOf(game: LibraryGame?) = LocalArtwork.current[game?.key].orEmpty()

@Composable
private fun artworkChanger(game: LibraryGame?): () -> Unit {
    val options = LocalTileOptions.current
    return remember(options, game) { { game?.let { options.open(TileItem(it), artwork = true) } } }
}
