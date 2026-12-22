package com.garulf.overwatch.games.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Text
import com.garulf.overwatch.AppContainer
import com.garulf.overwatch.apps.ui.AppsViewModel
import com.garulf.overwatch.games.NativeGame
import com.garulf.overwatch.games.play.GameAction
import com.garulf.overwatch.home.APP_NOT_INSTALLED_MESSAGE
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.ui.SettingsOverlay
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.shell.PageStores
import com.garulf.overwatch.ui.LocalProfilePickerOpen
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.FooterLevel
import com.garulf.overwatch.ui.footer.FooterScreenHints
import com.garulf.overwatch.ui.modal.ChoiceModal
import com.garulf.overwatch.ui.modal.MenuScrim
import com.garulf.overwatch.ui.theme.OverwatchColors
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun TileOptionsHost(container: AppContainer, profile: ProfileId, onSettings: () -> Unit) {
    val options = LocalTileOptions.current
    val item = options.item ?: return
    if (LocalProfilePickerOpen.current) {
        LaunchedEffect(options) { options.close() }
        return
    }
    SettingsOverlay(onDismiss = options::close) {
        Box(Modifier.fillMaxSize()) {
            if (options.editing) {
                ArtworkPicker(
                    title = item.title,
                    kinds = item.kinds,
                    selected = LocalArtwork.current[item.key].orEmpty(),
                    imageLoader = container.imageLoader,
                    search = container.steamGridDb::search,
                    choices = container.steamGridDb::choices,
                    onSave = { kind, url -> container.artworkStore.set(profile, item.key, kind, url) },
                    onSettings = {
                        options.close()
                        onSettings()
                    },
                    onDismiss = options::close,
                )
            } else {
                TileActions(item, container, profile, options)
            }
        }
    }
}

@Composable
private fun TileActions(item: TileItem, container: AppContainer, profile: ProfileId, options: TileOptions) {
    val app = item.app
    val apps = if (app != null) viewModel<AppsViewModel>(key = "apps", factory = container.appsViewModelFactory(profile)) else null
    val pinned = apps?.pinned?.collectAsStateWithLifecycle()?.value.orEmpty()
    val remote = if (app == null) remoteGame(container, profile, item.key) else null
    val state = remote?.state?.collectAsStateWithLifecycle()?.value
    val lists by remember(profile) { container.gameLists.observe(profile) }.collectAsStateWithLifecycle(null)
    val current = lists
    val scope = rememberCoroutineScope()
    var properties by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun run(label: String, action: suspend () -> String?) {
        busy = label
        scope.launch {
            try {
                error = action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "Couldn't complete that action. Try again."
            } finally {
                busy = null
            }
            if (error == null) options.close()
        }
    }

    when {
        error != null -> ChoiceModal<TileAction>(error.orEmpty(), emptyList(), {}, options::close)
        state?.waking == true && remote != null -> WakeDialog(state.hostName, onCancel = remote::cancelWake)
        busy != null -> Waiting(busy.orEmpty())
        properties -> TileProperties(item, state, remote, container, profile, options::close)
        state?.confirmingStop == true && remote != null -> ExitGameDialog(
            onConfirm = {
                run("Stopping...") {
                    remote.confirmStop()
                    remote.awaitAction()
                }
            },
            onCancel = options::close,
        )
        current == null || (remote != null && state?.entry == null && state?.message == null) -> Waiting("Loading...")
        else -> {
            val shortcut = com.garulf.overwatch.home.band.LocalHomeEditor.current?.shortcut(item.key, item.title)
            val menu = tileMenu(item, current, pinned, state?.model, shortcut?.label)
            ChoiceModal(
                title = item.title,
                groups = menu.groups,
                submenus = menu.submenus,
                onDismiss = options::close,
                onChoose = { action ->
                    when (action) {
                        TileAction.PLAY -> run(state?.model?.ui?.label ?: "Launching...") {
                            if (app != null) {
                                val result = container.appLauncher.launch(app, profile)
                                APP_NOT_INSTALLED_MESSAGE.takeIf { result == LaunchResult.NotFound }
                            } else {
                                requireNotNull(remote).play()
                                remote.awaitAction()
                            }
                        }
                        TileAction.SHORTCUT -> {
                            shortcut?.run?.invoke()
                            options.close()
                        }
                        TileAction.STOP -> remote?.askStop()
                        TileAction.REMOVE_RECENT -> {
                            options.close()
                            item.removeRecent?.invoke()
                        }
                        TileAction.ARTWORK -> options.open(item, artwork = true)
                        TileAction.FAVORITE -> run("Saving...") {
                            container.gameLists.favorite(profile, item.key, item.key !in current.favorites)
                            null
                        }
                        TileAction.HIDE -> if (app == null) {
                            run("Saving...") {
                                container.gameLists.hide(profile, item.key, item.key !in current.hidden)
                                null
                            }
                        } else {
                            apps?.hide(app)
                            options.close()
                        }
                        TileAction.PIN, TileAction.LEFT, TileAction.RIGHT -> {
                            if (app != null && apps != null) {
                                if (action == TileAction.PIN) apps.togglePin(app)
                                else apps.move(app, if (action == TileAction.LEFT) -1 else 1)
                            }
                            options.close()
                        }
                        TileAction.WAKE, TileAction.MOONLIGHT -> run("Starting...") {
                            requireNotNull(remote).runAction(if (action == TileAction.WAKE) GameAction.WAKE_PC else GameAction.OPEN_MOONLIGHT)
                            remote.awaitAction()
                        }
                        TileAction.PROPERTIES -> properties = true
                        TileAction.MANAGE -> Unit
                    }
                },
            )
        }
    }
}

@Composable
private fun remoteGame(container: AppContainer, profile: ProfileId, key: String): GameViewModel {
    val stores = remember(key) { PageStores() }
    DisposableEffect(stores) { onDispose { stores.retain(emptyList()) } }
    return viewModel(
        viewModelStoreOwner = stores.owner(Page.Game(key)),
        factory = container.gameViewModelFactory(profile, key, menuOnly = true),
    )
}

@Composable
private fun Waiting(label: String) {
    Box(Modifier.fillMaxSize().background(MenuScrim), contentAlignment = Alignment.Center) {
        Text(label, color = OverwatchColors.Text)
    }
}

@Composable
private fun TileProperties(
    item: TileItem,
    state: GameUiState?,
    remote: GameViewModel?,
    container: AppContainer,
    profile: ProfileId,
    onClose: () -> Unit,
) {
    FooterScreenHints(listOf(FooterHint.back("Close")), FooterLevel.Modal)
    if (item.app != null) {
        val stats by remember(profile) { container.database.launchDao().observe(profile.value) }.collectAsStateWithLifecycle(emptyList())
        val game = NativeGame(item.app, stats.firstOrNull { it.itemKey == item.key }?.lastLaunchedAt)
        PropertiesPanel(androidGamePropertyRows(game, Instant.now(), ZoneId.systemDefault()), onClose)
    } else if (state?.entry != null && remote != null) {
        val entry = state.entry
        PropertiesPanel(propertyRows(entry), onClose, steamArt = steamArtField(entry, remote::pinSteamApp))
    } else {
        Waiting(state?.message ?: GAME_GONE_MESSAGE)
    }
}
