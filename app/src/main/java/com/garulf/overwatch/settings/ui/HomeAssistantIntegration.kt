package com.garulf.overwatch.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.garulf.overwatch.ha.HaFailure
import com.garulf.overwatch.ha.LocalHomeAssistant
import com.garulf.overwatch.ha.homeAssistantAddress
import com.garulf.overwatch.ui.requestFocusIfAttached
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

private const val UNAVAILABLE = "Home Assistant controls are unavailable."
internal const val HOME_ASSISTANT_ACCESS = "Anyone using this TV can control devices and run scenes from Quick Access."
internal const val HOME_ASSISTANT_NETWORK = "Use HTTPS or a trusted local network. HTTP sends the token without encryption."

data class HomeAssistantActions(
    val address: Flow<String?> = flowOf(null),
    val connect: suspend (String, String) -> String? = { _, _ -> UNAVAILABLE },
    val disconnect: suspend () -> String? = { UNAVAILABLE },
)

private enum class ConnectionStep { ADDRESS, TOKEN }

@Composable
internal fun HomeAssistantIntegration(actions: HomeAssistantActions) {
    val address by actions.address.collectAsState(null)
    val scope = rememberCoroutineScope()
    val row = remember { FocusRequester() }
    var refocus by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf<ConnectionStep?>(null) }
    var pendingAddress by remember { mutableStateOf("") }
    var confirming by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(refocus) {
        if (refocus) {
            withFrameNanos {}
            row.requestFocusIfAttached()
            refocus = false
        }
    }

    fun close() {
        step = null
        error = null
        pendingAddress = ""
        refocus = true
    }

    fun submit(change: suspend () -> String?) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                error = change()
                if (error == null) close()
            } finally {
                busy = false
            }
        }
    }

    SettingRow(
        title = if (address == null) "Connect Home Assistant" else "Change Home Assistant connection",
        subtitle = address ?: HOME_ASSISTANT_ACCESS,
        modifier = Modifier.settingAnchor(Setting.HA.title).focusRequester(row),
        onClick = {
            if (!busy) {
                pendingAddress = address.orEmpty()
                error = null
                step = ConnectionStep.ADDRESS
            }
        },
    )
    when (step) {
        ConnectionStep.ADDRESS -> TextEntryPanel(
            title = "Home Assistant server URL",
            initial = pendingAddress,
            hint = "Include the protocol and port, for example http://homeassistant.local:8123. $HOME_ASSISTANT_NETWORK",
            error = error,
            submitLabel = "Next",
            onSubmit = { text ->
                try {
                    pendingAddress = homeAssistantAddress(text.trim())
                    error = null
                    step = ConnectionStep.TOKEN
                } catch (failure: HaFailure) {
                    error = failure.reason
                }
            },
            onClose = ::close,
        )
        ConnectionStep.TOKEN -> TextEntryPanel(
            title = "Long-lived access token for $pendingAddress",
            initial = "",
            hint = "Create a token in your Home Assistant profile under Security. $HOME_ASSISTANT_ACCESS",
            error = error,
            secret = true,
            submitLabel = if (busy) "Connecting…" else "Connect",
            onSubmit = { token -> submit { actions.connect(pendingAddress, token.trim()) } },
            onClose = {
                if (!busy) {
                    error = null
                    step = ConnectionStep.ADDRESS
                }
            },
        )
        null -> {
            error?.let { InfoRow(it) }
            if (address != null) {
                LocalHomeAssistant.current?.let { HomeAssistantFavorites(it) }
                SettingRow("Disconnect Home Assistant", onClick = { if (!busy) confirming = true })
            }
        }
    }
    if (confirming) {
        ConfirmDialog(
            title = "Disconnect Home Assistant?",
            prompt = "Remove the saved token and Home Assistant controls from this TV. Perch status indicators stay unchanged.",
            confirmLabel = "Disconnect",
            onConfirm = {
                confirming = false
                submit(actions.disconnect)
            },
            onCancel = { confirming = false },
        )
    }
}
