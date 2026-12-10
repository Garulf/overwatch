package com.garulf.overwatch.settings.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Text
import com.garulf.overwatch.backup.share.qrBitmap
import com.garulf.overwatch.plex.PLEX_LINK_PROMPT
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.plex.ServerChoice
import com.garulf.overwatch.plex.SignInState
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlin.math.ceil
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf

private const val PLEX_LINK_URL = "https://plex.tv/link"
private const val QR_SIZE_DP = 120
private const val MINUTE_MS = 60_000L
private const val CLOCK_TICK_MS = 10_000L

data class PlexActions(
    val state: StateFlow<SignInState>,
    val status: StateFlow<PlexStatus>,
    val serverName: Flow<String?>,
    val start: () -> Unit,
    val cancel: () -> Unit,
    val choose: (String) -> Unit,
    val signOut: () -> Unit,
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

internal fun minutesLeft(expiresAt: Long, now: Long): Long =
    ceil((expiresAt - now).coerceAtLeast(0) / MINUTE_MS.toDouble()).toLong().coerceAtLeast(1)

@Composable
internal fun PlexIntegration(actions: PlexActions) {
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
        is SignInState.ShowCode -> CodePanel(state)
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
private fun CodePanel(state: SignInState.ShowCode) {
    val now by produceState(System.currentTimeMillis(), state.expiresAt) {
        while (true) {
            delay(CLOCK_TICK_MS)
            value = System.currentTimeMillis()
        }
    }
    Row(Modifier.padding(horizontal = 10.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                state.code,
                color = OverwatchColors.Text,
                fontSize = 48.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.2.em,
            )
            Text(PLEX_LINK_PROMPT, color = OverwatchColors.Soft, fontSize = 11.sp)
            val minutes = minutesLeft(state.expiresAt, now)
            Text("Code expires in $minutes min", color = OverwatchColors.Muted, fontSize = 9.sp)
        }
        LinkQr()
    }
}

@Composable
private fun LinkQr() {
    val px = with(LocalDensity.current) { QR_SIZE_DP.dp.roundToPx() }
    val bitmap: ImageBitmap = remember(px) { qrBitmap(PLEX_LINK_URL, px) }
    Image(bitmap, contentDescription = "QR code for $PLEX_LINK_URL", modifier = Modifier.size(QR_SIZE_DP.dp))
}

@Composable
private fun SignOutConfirm(onConfirm: () -> Unit, onCancel: () -> Unit) {
    Dialog(onDismissRequest = onCancel) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { first.requestFocusIfAttached() }
        Column(
            modifier = Modifier
                .width(300.dp)
                .background(OverwatchColors.QuickAccessPanel, RoundedCornerShape(8.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DialogText("Sign out of Plex on this TV?")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DialogButton("Sign out", onConfirm, Modifier.focusRequester(first))
                DialogButton("Cancel", onCancel)
            }
        }
    }
}
