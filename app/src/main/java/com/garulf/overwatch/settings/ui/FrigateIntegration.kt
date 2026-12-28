package com.garulf.overwatch.settings.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.cameras.Camera
import com.garulf.overwatch.cameras.FrigateConnect
import com.garulf.overwatch.cameras.FrigateDetails
import com.garulf.overwatch.cameras.FrigateFailure
import com.garulf.overwatch.cameras.frigateAddress
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.ui.modal.RegisterModal
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

internal const val FRIGATE_TITLE = "Frigate cameras"
internal const val FRIGATE_CONNECT = "Connect Frigate"
internal const val FRIGATE_CHANGE = "Change Frigate connection"
internal const val FRIGATE_DISCONNECT = "Disconnect Frigate"
internal const val FRIGATE_OWNER_ONLY = "Only the owner can connect Frigate."
internal const val FRIGATE_NEEDS_PIN = "Set a PIN on the owner's profile first. Without one, anyone could open the cameras."
internal const val FRIGATE_ACCESS =
    "Only you can open Cameras. To share them, go to Profiles, pick a person and turn on Can view cameras."
internal const val FRIGATE_ADMIN = "This is a Frigate admin account. An account with the viewer role is enough and safer to keep on a TV."
internal const val FRIGATE_ADDRESS_HINT = "Use the port with a login, usually 8971, for example https://192.168.1.10:8971. " +
    "HTTP sends the password without encryption."

data class FrigateActions(
    val mainUser: Boolean = true,
    val details: Flow<FrigateDetails?> = flowOf(null),
    val connect: suspend (address: String, user: String, password: String, trusted: String?) -> FrigateConnect =
        { _, _, _, _ -> FrigateConnect.Failed("Frigate is unavailable.") },
    val disconnect: suspend () -> Unit = {},
    val cameras: suspend () -> List<Camera> = { emptyList() },
    val setOverview: suspend (camera: String, stream: String) -> Unit = { _, _ -> },
)

internal const val FRIGATE_ADDRESS = "Address"
internal const val FRIGATE_USER = "Username"
internal const val FRIGATE_PASSWORD = "Password"
private const val LOGIN_STAYS = "The username and password stay on this TV."
private const val ACCOUNT_HINT = "An account with the viewer role is enough."
private val LabelWidth = 90.dp

@Composable
internal fun FrigateIntegration(actions: FrigateActions, active: Profile) {
    val details by actions.details.collectAsState(null)
    when {
        !actions.mainUser -> InfoRow(FRIGATE_TITLE, SET_ON_MAIN_USER)
        !active.id.isOwner -> InfoRow(FRIGATE_TITLE, FRIGATE_OWNER_ONLY)
        !active.hasPin && details == null -> InfoRow(FRIGATE_TITLE, FRIGATE_NEEDS_PIN)
        else -> FrigateConnection(actions, details, active.hasPin)
    }
}

@Composable
private fun FrigateConnection(actions: FrigateActions, details: FrigateDetails?, hasPin: Boolean) {
    val scope = rememberCoroutineScope()
    val row = remember { FocusRequester() }
    var refocus by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var untrusted by remember { mutableStateOf<String?>(null) }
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
        password = ""
        untrusted = null
        refocus = true
    }

    fun connect(trusted: String?) {
        if (busy) return
        busy = true
        error = null
        untrusted = null
        scope.launch {
            try {
                when (val answer = actions.connect(address, user, password, trusted)) {
                    FrigateConnect.Connected -> close()
                    is FrigateConnect.Untrusted -> untrusted = answer.fingerprint
                    is FrigateConnect.Failed -> error = answer.reason
                }
            } finally {
                busy = false
            }
        }
    }

    fun submit() {
        if (busy) return
        val typed = try {
            frigateAddress(address).toString()
        } catch (failure: FrigateFailure) {
            error = failure.reason
            return
        }
        when {
            user.isBlank() -> error = "Enter a username."
            password.isEmpty() -> error = "Enter the password."
            else -> {
                address = typed
                user = user.trim()
                connect(null)
            }
        }
    }

    SettingRow(
        title = if (details == null) FRIGATE_CONNECT else FRIGATE_CHANGE,
        subtitle = details?.address ?: FRIGATE_ACCESS,
        modifier = Modifier.focusRequester(row),
        anchor = FRIGATE_TITLE,
        onClick = {
            if (!busy) {
                address = details?.address.orEmpty()
                error = null
                editing = true
            }
        },
    )
    if (editing) {
        BackHandler { if (!busy) close() }
        RegisterModal()
        LoginForm(error) { first ->
            LoginField(FRIGATE_ADDRESS, address, { address = it }, Modifier.focusRequester(first))
            LoginField(FRIGATE_USER, user, { user = it })
            LoginField(FRIGATE_PASSWORD, password, { password = it }, secret = true)
            InfoRow(LOGIN_STAYS, "$FRIGATE_ADDRESS_HINT $ACCOUNT_HINT")
            error?.let { InfoRow(it) }
            SettingRow(title = if (busy) "Connecting…" else "Connect", onClick = ::submit)
        }
    } else if (details != null) {
        if (!hasPin) InfoRow("Cameras are hidden", FRIGATE_NEEDS_PIN)
        if (details.admin) InfoRow("Admin account", FRIGATE_ADMIN)
        OverviewStreams(actions, details)
        SettingRow(FRIGATE_DISCONNECT) { if (!busy) confirming = true }
    }
    untrusted?.let { fingerprint ->
        ConfirmDialog(
            title = "Trust this Frigate server?",
            prompt = "It uses a certificate this TV doesn't know, which is normal for Frigate. " +
                "The TV will only connect while the certificate stays the same.\n\nSHA-256: $fingerprint",
            confirmLabel = "Trust",
            onConfirm = { connect(fingerprint) },
            onCancel = { untrusted = null },
            role = DialogRole.PRIMARY,
        )
    }
    if (confirming) {
        ConfirmDialog(
            title = "Disconnect Frigate?",
            prompt = "This removes the saved login from this TV and hides Cameras for everyone.",
            confirmLabel = "Disconnect",
            onConfirm = {
                confirming = false
                scope.launch {
                    actions.disconnect()
                    refocus = true
                }
            },
            onCancel = { confirming = false },
        )
    }
}

/** Keeps the whole form on screen, as focusing a field only scrolls to that field. */
@Composable
private fun LoginForm(error: String?, content: @Composable (first: FocusRequester) -> Unit) {
    val first = remember { FocusRequester() }
    val whole = remember { BringIntoViewRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        first.requestFocusIfAttached()
    }
    LaunchedEffect(error) {
        repeat(2) { withFrameNanos {} }
        whole.bringIntoView()
    }
    Column(Modifier.bringIntoViewRequester(whole)) { content(first) }
}

@Composable
private fun LoginField(
    label: String,
    text: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    secret: Boolean = false,
) {
    val focusManager = LocalFocusManager.current
    Row(Modifier.padding(start = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            color = OverwatchColors.MenuLabel,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            modifier = Modifier.settingsFieldSpacing().width(LabelWidth),
        )
        EntryField(
            text = text,
            onTextChange = onTextChange,
            secret = secret,
            onDone = { focusManager.moveFocus(FocusDirection.Down) },
            modifier = modifier.weight(1f).semantics { contentDescription = label },
        )
    }
}

@Composable
private fun OverviewStreams(actions: FrigateActions, details: FrigateDetails) {
    val scope = rememberCoroutineScope()
    var cameras by remember(details.address) { mutableStateOf(emptyList<Camera>()) }
    LaunchedEffect(details.address) {
        cameras = try {
            actions.cameras()
        } catch (_: FrigateFailure) {
            emptyList()
        }
    }
    cameras.filter { it.streams.size > 1 }.forEach { camera ->
        ValueRow(
            title = "${camera.name} overview",
            options = camera.streams,
            current = camera.overview(details.overview[camera.id]),
            label = { it.label },
            onPick = { stream -> scope.launch { actions.setOverview(camera.id, stream.name) } },
            subtitle = "Stream for the small picture. Full screen uses the other one.",
        )
    }
}
