package com.garulf.overwatch.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.garulf.overwatch.AppContainer
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.gamestream.PairedWake
import com.garulf.overwatch.gamestream.displayName
import com.garulf.overwatch.ha.HaEntity
import com.garulf.overwatch.ha.HaFailure
import com.garulf.overwatch.ha.HaPanelState
import com.garulf.overwatch.ha.HaSession
import com.garulf.overwatch.settings.SettingsAccess
import com.garulf.overwatch.settings.SettingsArea
import com.garulf.overwatch.settings.ui.ConfirmDialog
import com.garulf.overwatch.settings.ui.DialogButton
import com.garulf.overwatch.settings.ui.DialogRole
import com.garulf.overwatch.settings.ui.DialogText
import com.garulf.overwatch.settings.ui.SettingsDialog
import com.garulf.overwatch.settings.ui.SettingsOverlay
import com.garulf.overwatch.ui.modal.ChoiceModal
import com.garulf.overwatch.ui.modal.ModalRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow

private const val PAIR_PC = "Pair your gaming PC in Settings > Integrations > Moonlight."
private const val NO_SCENES = "No scenes are available. Check your scenes in Home Assistant."
private val confirmKeys = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.ButtonA)

internal fun nightLock(item: MenuItem, access: SettingsAccess): String? = when {
    access.isLocked(SettingsArea.INTEGRATIONS) -> "Ask the owner to unlock Integrations for this profile."
    item == MenuItem.MOVIES && access.isLocked(SettingsArea.NOTIFICATIONS) ->
        "Ask the owner to unlock Notifications for this profile."
    else -> null
}

@Composable
internal fun NightDialog(
    container: AppContainer,
    item: MenuItem,
    movieNight: Boolean,
    access: SettingsAccess,
    onDismiss: () -> Unit,
    onFinish: (ShellEvent, String?) -> Unit,
) {
    val lock = nightLock(item, access)
    when {
        item == MenuItem.MOVIES && movieNight -> ConfirmDialog(
            title = "End movie night?",
            prompt = "Overwatch will use your usual notification settings. The Home Assistant scene will stay as it is.",
            confirmLabel = "End movie night",
            onConfirm = { onFinish(ShellEvent.EndMovieNight, null) },
            onCancel = onDismiss,
            role = DialogRole.PRIMARY,
        )
        lock != null -> NightUnavailable(item, lock, onDismiss, onFinish)
        item == MenuItem.MOVIES -> {
            val session by container.homeAssistant.session.collectAsStateWithLifecycle()
            MovieNightDialog(session, onDismiss, onFinish)
        }
        item == MenuItem.GAMES -> GameNightDialog(
            container.gameHost::pairedPc,
            container.accessories.controllerConnected,
            container.gameHost::wakePaired,
            onDismiss,
            onFinish,
        )
    }
}

@Composable
internal fun MovieNightDialog(
    session: HaSession?,
    onDismiss: () -> Unit,
    onFinish: (ShellEvent, String?) -> Unit,
) {
    if (session == null) {
        NightUnavailable(MenuItem.MOVIES, "Connect Home Assistant in Settings > Integrations.", onDismiss, onFinish)
    } else {
        key(session) { MovieNightScenes(session, onDismiss, onFinish) }
    }
}

@Composable
private fun MovieNightScenes(
    session: HaSession,
    onDismiss: () -> Unit,
    onFinish: (ShellEvent, String?) -> Unit,
) {
    var panel by remember { mutableStateOf<HaPanelState?>(null) }
    var selected by remember { mutableStateOf<HaEntity?>(null) }
    var starting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(session) {
        session.refresh()
        panel = session.state.value
    }
    val scene = selected
    val scenes = panel?.availableScenes.orEmpty()
    val failure = error ?: panel?.error
    when {
        failure != null -> NightUnavailable(MenuItem.MOVIES, failure, onDismiss, onFinish)
        panel == null -> NightProgress("Loading scenes...", onDismiss)
        scenes.isEmpty() -> NightUnavailable(MenuItem.MOVIES, NO_SCENES, onDismiss, onFinish)
        scene == null -> SettingsOverlay(onDismiss) {
            ChoiceModal(
                title = "Movie night · Choose a scene",
                groups = listOf(scenes.map { ModalRow(it, "${it.name} · ${it.room}") }),
                onChoose = { selected = it },
                onDismiss = onDismiss,
            )
        }
        !starting -> StartNightDialog(
            title = "Movie night",
            prompt = "Run ${scene.name} in ${scene.room} and open Movies? " +
                "Overwatch notification pop-ups will pause until you leave Movies.",
            confirmLabel = "Start movie night",
            onConfirm = { starting = true },
            onCancel = onDismiss,
        )
        else -> {
            NightProgress("Starting movie night...", onDismiss)
            LaunchedEffect(scene.id) {
                try {
                    session.activateScene(scene.id)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    error = (failure as? HaFailure)?.reason ?: "Couldn’t run this Home Assistant scene."
                    return@LaunchedEffect
                }
                ensureActive()
                onFinish(ShellEvent.StartMovieNight, "Notification pop-ups paused until you leave Movies.")
            }
        }
    }
}

@Composable
internal fun GameNightDialog(
    pairedPc: suspend () -> GameHostConfig?,
    controllerConnected: Flow<Boolean>,
    wake: suspend (GameHostConfig) -> PairedWake,
    onDismiss: () -> Unit,
    onFinish: (ShellEvent, String?) -> Unit,
) {
    val controller by controllerConnected.collectAsStateWithLifecycle(null)
    var target by remember { mutableStateOf<GameHostConfig?>(null) }
    var starting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try {
            target = pairedPc()
            if (target == null) error = PAIR_PC
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = "Couldn’t check your paired PC."
        }
    }
    val pc = target
    val failure = error
    val status by rememberUpdatedState(
        if (controller == true) "Controller connected." else "No controller connected. You can connect one later.",
    )
    when {
        failure != null -> NightUnavailable(MenuItem.GAMES, failure, onDismiss, onFinish)
        pc == null || controller == null -> NightProgress("Checking PC and controller...", onDismiss)
        !starting -> StartNightDialog(
            title = "Game night",
            prompt = "$status\n\nWake ${pc.displayName()} if needed and open Games?",
            confirmLabel = "Start game night",
            onConfirm = { starting = true },
            onCancel = onDismiss,
        )
        else -> {
            NightProgress("Checking ${pc.displayName()}...", onDismiss)
            LaunchedEffect(pc) {
                val result = try {
                    wake(pc)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    PairedWake.FAILED
                }
                ensureActive()
                fun openGames(message: String) = onFinish(ShellEvent.Choose(MenuItem.GAMES), "$message $status")
                when (result) {
                    PairedWake.AWAKE -> openGames("PC is online.")
                    PairedWake.WAKING -> openGames("PC is already waking.")
                    PairedWake.SENT -> openGames("Wake request sent.")
                    PairedWake.NEEDS_PAIRING -> error = "Check the PC pairing in Settings > Integrations > Moonlight."
                    PairedWake.NO_MAC -> error = "Turn on the PC and open Games so Overwatch can learn its wake address."
                    PairedWake.FAILED -> error = "Couldn’t send a wake request. Check your network."
                }
            }
        }
    }
}

@Composable
private fun StartNightDialog(
    title: String,
    prompt: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    SettingsDialog(
        title = title,
        onDismiss = onCancel,
        buttons = { first ->
            val start = Modifier.focusRequester(first).onPreviewKeyEvent {
                it.key in confirmKeys && it.nativeKeyEvent.repeatCount > 0
            }
            DialogButton(confirmLabel, onConfirm, start, DialogRole.PRIMARY)
            DialogButton("Cancel", onCancel)
        },
    ) { DialogText(prompt, last = true) }
}

@Composable
private fun NightProgress(title: String, onDismiss: () -> Unit) {
    SettingsOverlay(onDismiss) { ChoiceModal<Unit>(title, emptyList(), {}, onDismiss) }
}

@Composable
private fun NightUnavailable(
    item: MenuItem,
    reason: String,
    onDismiss: () -> Unit,
    onFinish: (ShellEvent, String?) -> Unit,
) {
    ConfirmDialog(
        title = if (item == MenuItem.MOVIES) "Movie night unavailable" else "Game night unavailable",
        prompt = reason,
        confirmLabel = "Open ${item.label} only",
        onConfirm = { onFinish(ShellEvent.Choose(item), null) },
        onCancel = onDismiss,
        role = DialogRole.PRIMARY,
    )
}
