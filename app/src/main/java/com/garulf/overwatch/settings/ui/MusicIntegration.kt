package com.garulf.overwatch.settings.ui

import androidx.activity.compose.BackHandler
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
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.modal.RegisterModal
import com.garulf.overwatch.ui.requestFocusIfAttached
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

private const val UNAVAILABLE = "Music Assistant is unavailable."
internal const val MUSIC_TITLE = "Music Assistant"
internal const val MUSIC_CONNECT = "Connect Music Assistant"
internal const val MUSIC_CHANGE = "Change Music Assistant connection"
internal const val MUSIC_DISCONNECT = "Disconnect Music Assistant"
internal const val MUSIC_ADDRESS = "Address"
internal const val MUSIC_USER = "Username"
internal const val MUSIC_SECRET = "Password"
internal const val MUSIC_ACCESS = "Anyone using this TV can browse this library and play it on its speakers."
internal const val MUSIC_NEEDS_NEXT = "Music only has a page in the Next interface. Turn it on under Display > Interface Style."
internal const val MUSIC_ADDRESS_HINT = "For example http://192.168.1.10:8095. HTTP sends the password without encryption."
internal const val MUSIC_TOKEN_HINT = "If you sign in with Home Assistant, leave the username empty and enter a long-lived token as the password."
internal const val MUSIC_NO_SECRET = "Enter the password."
private const val PASSWORD_NOT_KEPT = "The password isn't saved. This TV keeps its own token."

data class MusicActions(
    val address: Flow<String?> = flowOf(null),
    val connect: suspend (address: String, user: String, secret: String) -> String? = { _, _, _ -> UNAVAILABLE },
    val disconnect: suspend () -> String? = { UNAVAILABLE },
)

@Composable
internal fun MusicIntegration(actions: MusicActions) {
    val connected by actions.address.collectAsState(null)
    val scope = rememberCoroutineScope()
    val row = remember { FocusRequester() }
    var refocus by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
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
        editing = false
        error = null
        secret = ""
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
        title = if (connected == null) MUSIC_CONNECT else MUSIC_CHANGE,
        subtitle = connected ?: MUSIC_ACCESS,
        modifier = Modifier.focusRequester(row),
        anchor = MUSIC_TITLE,
        onClick = {
            if (!busy) {
                address = connected.orEmpty()
                error = null
                editing = true
            }
        },
    )
    if (editing) {
        BackHandler { if (!busy) close() }
        RegisterModal()
        LoginForm(error) { first ->
            LoginField(MUSIC_ADDRESS, address, { address = it }, Modifier.focusRequester(first))
            LoginField(MUSIC_USER, user, { user = it })
            LoginField(MUSIC_SECRET, secret, { secret = it }, secret = true)
            InfoRow(PASSWORD_NOT_KEPT, "$MUSIC_ADDRESS_HINT $MUSIC_TOKEN_HINT")
            error?.let { InfoRow(it) }
            SettingRow(title = if (busy) "Connecting…" else "Connect") {
                if (secret.isEmpty()) error = MUSIC_NO_SECRET else submit { actions.connect(address, user, secret) }
            }
        }
    } else {
        error?.let { InfoRow(it) }
        if (connected != null) {
            if (interfaceStyle() != InterfaceStyle.NEXT) InfoRow("Music is hidden", MUSIC_NEEDS_NEXT)
            SettingRow(MUSIC_DISCONNECT) { if (!busy) confirming = true }
        }
    }
    if (confirming) {
        ConfirmDialog(
            title = "Disconnect Music Assistant?",
            prompt = "This removes the login from this TV and hides Music. Your library and the Music Assistant TV app stay as they are.",
            confirmLabel = "Disconnect",
            onConfirm = {
                confirming = false
                submit(actions.disconnect)
            },
            onCancel = { confirming = false },
        )
    }
}
