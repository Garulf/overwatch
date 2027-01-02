package com.garulf.overwatch.settings.ui

import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalContext
import com.garulf.overwatch.plex.companion.ADVERTISE_PLAYER
import com.garulf.overwatch.plex.player.SKIP_INTROS
import com.garulf.overwatch.plex.player.SKIP_CREDITS
import com.garulf.overwatch.plex.player.playbackPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.garulf.overwatch.plex.PLEX_LINK_PROMPT
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.plex.ServerChoice
import com.garulf.overwatch.plex.SignInState
import com.garulf.overwatch.ui.requestFocusIfAttached
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf

internal const val PLEX_LINK_URL = "https://plex.tv/link"
internal const val PLEX_RECEIVER_LABEL = "Advertise as Plex player"
internal const val PLEX_PLAYER_LABEL = "Use built-in Plex client"
internal const val LIVE_TV_LABEL = "Live TV"
internal const val LIVE_TV_DESCRIPTION =
    "Live channels in the Next interface. Choose who else can watch in Profiles."
internal const val LIVE_FREE_LABEL = "Free channels"
internal const val LIVE_FREE_DESCRIPTION = "Philadelphia news and weather plus Plex's free channels. No tuner needed."
internal const val LIVE_TUNER_LABEL = "My tuner"
internal const val LIVE_TUNER_DESCRIPTION = "Channels from the tuner on your Plex server."
internal const val LIVE_REST_LABEL = "Change channels without OK"
internal const val LIVE_REST_DESCRIPTION = "Switches as soon as you stop on a channel in the list over live TV."
internal const val PLEX_PLAYER_DESCRIPTION = "Browse and watch in Overwatch. Turn off for the original grid and Plex app playback."

data class PlexActions(
    val state: StateFlow<SignInState>,
    val status: StateFlow<PlexStatus>,
    val serverName: Flow<String?>,
    val start: () -> Unit,
    val cancel: () -> Unit,
    val choose: (String) -> Unit,
    val signOut: () -> Unit,
    val setBuiltInPlayer: (Boolean) -> Unit = {},
    val setLiveTv: (Boolean) -> Unit = {},
    val setLiveFree: (Boolean) -> Unit = {},
    val setLiveTuner: (Boolean) -> Unit = {},
    val setLiveChangeOnRest: (Boolean) -> Unit = {},
    val checkTuner: suspend () -> String = { LIVE_TUNER_DESCRIPTION },
) {
    companion object {
        val Unavailable = PlexActions(
            state = MutableStateFlow(SignInState.Idle),
            status = MutableStateFlow(PlexStatus.SignedOut),
            serverName = flowOf(null),
            start = {},
            cancel = {},
            choose = {},
            signOut = {},
        )
    }
}

internal fun plexSubtitle(status: PlexStatus, serverName: String?): String = when (status) {
    PlexStatus.Loading -> ""
    PlexStatus.SignedOut -> "Not signed in"
    PlexStatus.Ready -> serverName?.let { "Connected to $it" } ?: "Connected"
    PlexStatus.Unreachable -> "Server unreachable"
    PlexStatus.NeedsSignIn -> "Signed out by Plex. Sign in again."
    PlexStatus.NotLinked -> ""
}

internal data class LiveSwitches(val on: Boolean, val free: Boolean, val tuner: Boolean, val changeOnRest: Boolean)

/** [live] is null for anyone but the owner, who alone decides about Live TV. */
@Composable
internal fun PlexIntegration(actions: PlexActions, builtInPlayer: Boolean = false, live: LiveSwitches? = null) {
    val status by actions.status.collectAsState()
    val serverName by actions.serverName.collectAsState(null)
    val state by actions.state.collectAsState()
    var panelOpen by remember { mutableStateOf(false) }
    var confirmingSignOut by remember { mutableStateOf(false) }
    var refocusRow by remember { mutableStateOf(false) }
    val plexRow = remember { FocusRequester() }
    val cancel by rememberUpdatedState(actions.cancel)

    val closePanel = {
        panelOpen = false
        refocusRow = true
        actions.cancel()
    }
    val currentClosePanel by rememberUpdatedState(closePanel)
    BackHandler(enabled = panelOpen, onBack = closePanel)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && panelOpen) currentClosePanel()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            cancel()
        }
    }
    LaunchedEffect(state::class) {
        if (state is SignInState.Connected) panelOpen = false
        if (panelOpen || state is SignInState.Connected) refocusRow = true
    }
    LaunchedEffect(refocusRow, status) {
        if (!refocusRow) return@LaunchedEffect
        withFrameNanos {}
        plexRow.requestFocusIfAttached()
        refocusRow = false
    }

    SettingRow(
        title = "Plex",
        subtitle = plexSubtitle(status, serverName),
        modifier = Modifier.focusRequester(plexRow),
        onClick = {
            when {
                status == PlexStatus.Loading -> Unit
                panelOpen -> closePanel()
                status == PlexStatus.SignedOut || status == PlexStatus.NeedsSignIn -> {
                    panelOpen = true
                    actions.start()
                }
            }
        },
    )
    if (panelOpen) SignInPanel(state, actions, onCancel = closePanel)
    MainUserRow(PLEX_PLAYER_LABEL) {
        ToggleRow(
            title = PLEX_PLAYER_LABEL,
            subtitle = PLEX_PLAYER_DESCRIPTION,
            on = builtInPlayer,
            onToggle = actions.setBuiltInPlayer,
        )
    }
    if (live != null) LiveRows(live, actions)
    if (builtInPlayer) {
        val preferences = LocalContext.current.playbackPreferences()
        MainUserRow(PLEX_RECEIVER_LABEL) {
            var advertised by remember { mutableStateOf(preferences.getBoolean(ADVERTISE_PLAYER, false)) }
            ToggleRow(
                PLEX_RECEIVER_LABEL,
                "Let devices on your home network see and control Plex playback while Overwatch is open.",
                on = advertised,
            ) {
                preferences.edit().putBoolean(ADVERTISE_PLAYER, it).apply()
                advertised = it
            }
        }
        for ((key, label) in listOf(SKIP_INTROS to "Skip intros automatically", SKIP_CREDITS to "Skip credits automatically")) {
            MainUserRow(label) {
                var enabled by remember(key) { mutableStateOf(preferences.getBoolean(key, false)) }
                ToggleRow(label, "When Plex provides a marker", on = enabled) {
                    preferences.edit().putBoolean(key, it).apply()
                    enabled = it
                }
            }
        }
    }
    if (status != PlexStatus.SignedOut) SettingRow(title = "Sign out", onClick = { confirmingSignOut = true })
    if (confirmingSignOut) {
        SignOutConfirm(
            onConfirm = {
                confirmingSignOut = false
                refocusRow = true
                actions.signOut()
            },
            onCancel = { confirmingSignOut = false },
        )
    }
}

@Composable
private fun SignInPanel(state: SignInState, actions: PlexActions, onCancel: () -> Unit) {
    when (state) {
        SignInState.Idle, SignInState.RequestingCode -> InfoRow("Getting a code...")
        is SignInState.ShowCode -> DeviceCodePanel(state.code, PLEX_LINK_PROMPT, PLEX_LINK_URL, state.expiresAt)
        SignInState.FindingServer -> InfoRow("Finding your server...")
        is SignInState.ChooseServer -> {
            InfoRow("Choose a server")
            state.servers.forEach { ServerRow(it, actions.choose) }
        }
        is SignInState.Connected -> Unit
        is SignInState.Failed -> {
            InfoRow(state.message)
            SettingRow(title = "Try again", onClick = actions.start)
        }
    }
    SettingRow(title = "Cancel", onClick = onCancel)
}

@Composable
private fun ServerRow(server: ServerChoice, choose: (String) -> Unit) =
    SettingRow(title = server.name, onClick = { choose(server.machineId) })

@Composable
private fun SignOutConfirm(onConfirm: () -> Unit, onCancel: () -> Unit) {
    ConfirmDialog(
        title = "Sign out of Plex?",
        prompt = "This TV forgets the Plex account and clears the Plex lists it saved. You can sign in again later.",
        confirmLabel = "Sign out",
        onConfirm = onConfirm,
        onCancel = onCancel,
    )
}

@Composable
private fun LiveRows(live: LiveSwitches, actions: PlexActions) {
    MainUserRow(LIVE_TV_LABEL) {
        ToggleRow(LIVE_TV_LABEL, LIVE_TV_DESCRIPTION, on = live.on, onToggle = actions.setLiveTv)
    }
    if (!live.on) return
    MainUserRow(LIVE_FREE_LABEL) {
        ToggleRow(LIVE_FREE_LABEL, LIVE_FREE_DESCRIPTION, on = live.free, onToggle = actions.setLiveFree)
    }
    MainUserRow(LIVE_TUNER_LABEL) {
        val found by produceState(LIVE_TUNER_DESCRIPTION, live.tuner) { value = if (live.tuner) actions.checkTuner() else LIVE_TUNER_DESCRIPTION }
        ToggleRow(LIVE_TUNER_LABEL, found, on = live.tuner, onToggle = actions.setLiveTuner)
    }
    MainUserRow(LIVE_REST_LABEL) {
        ToggleRow(LIVE_REST_LABEL, LIVE_REST_DESCRIPTION, on = live.changeOnRest, onToggle = actions.setLiveChangeOnRest)
    }
}
