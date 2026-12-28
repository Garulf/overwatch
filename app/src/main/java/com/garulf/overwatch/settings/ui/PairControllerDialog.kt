package com.garulf.overwatch.settings.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.garulf.overwatch.controllers.AndroidControllerRadio
import com.garulf.overwatch.controllers.ControllerPairing
import com.garulf.overwatch.controllers.NearbyDevice
import com.garulf.overwatch.controllers.PAIRING_PERMISSIONS
import com.garulf.overwatch.controllers.PairAttempt
import com.garulf.overwatch.controllers.PairPhase
import com.garulf.overwatch.controllers.PairingMode
import com.garulf.overwatch.controllers.PairingState
import com.garulf.overwatch.controllers.canPairControllers
import com.garulf.overwatch.home.AccessoryKind
import com.garulf.overwatch.quick.SettingsIntents
import com.garulf.overwatch.ui.requestFocusIfAttached

internal val PairingMode.title: String
    get() = when (this) {
        PairingMode.PICK -> "Pair a controller"
        PairingMode.RECLAIM -> "Use a controller here"
    }

private val PairingMode.instructions: String
    get() = when (this) {
        PairingMode.PICK -> "Hold the controller's pair button until its light flashes, then pick it here."
        PairingMode.RECLAIM -> "Hold the controller's pair button until its light flashes. " +
            "If this TV knows the controller, it pairs by itself. If not, pick it here."
    }

internal class PairControllerActions(
    val pair: (NearbyDevice) -> Unit,
    val search: () -> Unit,
    val openAndroidPairing: () -> Unit,
    val openAndroidSettings: () -> Unit,
    val close: () -> Unit,
)

@Composable
internal fun PairControllerDialog(mode: PairingMode, launch: (Intent) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(context.canPairControllers()) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed = context.canPairControllers()
    }
    LaunchedEffect(Unit) { if (!allowed) permission.launch(PAIRING_PERMISSIONS) }
    LifecycleResumeEffect(context) {
        allowed = context.canPairControllers()
        onPauseOrDispose {}
    }
    if (!allowed) {
        NearbyDevicesNeeded(mode, { launch(SettingsIntents.appDetails(context.packageName)) }, onClose)
        return
    }
    val scope = rememberCoroutineScope()
    val pairing = remember { ControllerPairing(AndroidControllerRadio(context.applicationContext), scope, mode) }
    val state by pairing.state.collectAsStateWithLifecycle()
    LifecycleStartEffect(pairing) {
        // Android's own pairing prompt can stop this screen while an attempt is under way.
        if (pairing.state.value.attempt == null) pairing.search()
        onStopOrDispose { pairing.pauseSearch() }
    }
    PairControllerContent(
        state,
        PairControllerActions(
            pair = pairing::pair,
            search = pairing::search,
            openAndroidPairing = { launch(SettingsIntents.pairAccessory()) },
            openAndroidSettings = { launch(SettingsIntents.accessories()) },
            close = onClose,
        ),
        mode,
    )
}

@Composable
private fun NearbyDevicesNeeded(mode: PairingMode, openAppSettings: () -> Unit, onClose: () -> Unit) {
    SettingsDialogFrame(mode.title, onClose) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { first.requestFocusIfAttached() }
        DialogText("Overwatch needs the Nearby devices permission to find controllers.")
        SettingRow(
            "Open app permissions", "Allow Nearby devices, then come back",
            modifier = Modifier.focusRequester(first), onClick = openAppSettings,
        )
        SettingRow("Done", onClick = onClose)
    }
}

@Composable
internal fun PairControllerContent(
    state: PairingState,
    actions: PairControllerActions,
    mode: PairingMode = PairingMode.PICK,
) {
    val attempt = state.attempt
    val underWay = attempt != null && attempt.phase != PairPhase.CONNECTED
    SettingsDialogFrame(mode.title, if (underWay) actions.search else actions.close) {
        when {
            attempt != null -> AttemptRows(attempt, actions)
            !state.bluetoothOn -> BluetoothOffRows(actions)
            else -> SearchRows(state, actions, mode)
        }
    }
}

@Composable
private fun BluetoothOffRows(actions: PairControllerActions) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusIfAttached() }
    InfoRow("Bluetooth is off", "Turn it on in Android settings, then search again.")
    SettingRow("Open Android settings", modifier = Modifier.focusRequester(first), onClick = actions.openAndroidSettings)
    SettingRow("Search again", onClick = actions.search)
    SettingRow("Done", onClick = actions.close)
}

@Composable
private fun SearchRows(state: PairingState, actions: PairControllerActions, mode: PairingMode) {
    var showAll by remember { mutableStateOf(false) }
    val devices = state.devices
        .filter { it.kind == AccessoryKind.CONTROLLER || showAll && it.name.isNotBlank() }
        .sortedBy { it.kind != AccessoryKind.CONTROLLER }
    val first = remember { FocusRequester() }
    LaunchedEffect(devices.isEmpty()) {
        withFrameNanos {}
        first.requestFocusIfAttached()
    }
    DialogText(mode.instructions)
    Column(Modifier.verticalScroll(rememberScrollState())) {
        if (devices.isEmpty()) {
            if (state.searching) InfoRow("Looking for controllers...")
            else InfoRow("No controllers found", "Check that the light is flashing, then search again.")
        }
        devices.forEachIndexed { index, device ->
            key(device.address) {
                SettingRow(
                    title = device.label,
                    subtitle = if (device.known) "Paired with this TV before" else null,
                    value = if (device.kind == AccessoryKind.CONTROLLER) null else device.kind.label,
                    modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                    anchor = null,
                ) { actions.pair(device) }
            }
        }
        SettingRow(
            title = "Search again",
            value = if (state.searching) "Searching..." else null,
            modifier = if (devices.isEmpty()) Modifier.focusRequester(first) else Modifier,
        ) { if (!state.searching) actions.search() }
        ToggleRow("Show all devices", "For a controller that isn't listed", on = showAll) { showAll = it }
        SettingRow("Done", onClick = actions.close)
    }
}

@Composable
private fun AttemptRows(attempt: PairAttempt, actions: PairControllerActions) {
    val device = attempt.device
    val first = remember { FocusRequester() }
    LaunchedEffect(attempt.phase) {
        withFrameNanos {}
        first.requestFocusIfAttached()
    }
    val focused = Modifier.focusRequester(first)
    InfoRow(device.label, attempt.message(), anchor = "")
    when (attempt.phase) {
        PairPhase.PAIRING, PairPhase.CONNECTING -> SettingRow("Back to search", modifier = focused, onClick = actions.search)
        PairPhase.CONNECTED -> {
            SettingRow("Done", modifier = focused, onClick = actions.close)
            SettingRow("Pair another controller", onClick = actions.search)
        }
        PairPhase.WAITING -> {
            if (device.known) SettingRow("Open Android settings", modifier = focused, onClick = actions.openAndroidSettings)
            else SettingRow("Open Android pairing", modifier = focused, onClick = actions.openAndroidPairing)
            SettingRow("Back to search", onClick = actions.search)
        }
        PairPhase.FAILED -> {
            SettingRow("Try again", modifier = focused) { actions.pair(device) }
            SettingRow("Back to search", onClick = actions.search)
        }
    }
}

private val NearbyDevice.label get() = name.ifBlank { kind.label }

private fun PairAttempt.message(): String = when (phase) {
    PairPhase.PAIRING -> "Pairing... If Android asks, choose Pair."
    PairPhase.CONNECTING -> "Paired. Connecting..."
    PairPhase.CONNECTED -> "Connected"
    PairPhase.WAITING ->
        if (device.known) "This TV already knows this controller, but it isn't connected. Press its Home button. " +
            "If that doesn't help, forget it in Android settings and pair it again."
        else "Paired, but not connected yet. Press the controller's Home button. " +
            "If that doesn't help, finish in Android's pairing screen."
    PairPhase.FAILED -> "Couldn't pair. Put the controller back in pairing mode and try again."
}
