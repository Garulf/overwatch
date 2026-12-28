package com.garulf.overwatch.settings.ui

import android.content.Intent
import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.controllers.PairingMode
import com.garulf.overwatch.home.AccessoryKind
import com.garulf.overwatch.home.inputKind
import com.garulf.overwatch.home.nativeBatteryPercent
import com.garulf.overwatch.quick.SettingsIntents
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlinx.coroutines.delay

internal data class Pad(val id: Int, val name: String, val player: Int, val battery: Int?)

internal fun assignPlayers(pads: List<Pad>): List<Pad> {
    val taken = pads.map { it.player }.filter { it > 0 }.toMutableSet()
    return pads.map { pad ->
        if (pad.player > 0) pad else pad.copy(player = generateSequence(1) { it + 1 }.first { taken.add(it) })
    }.sortedBy { it.player }
}

private fun connectedPads() = assignPlayers(InputDevice.getDeviceIds().asList().mapNotNull { id ->
    val device = InputDevice.getDevice(id) ?: return@mapNotNull null
    if (device.isVirtual || inputKind(device.name, device.sources, device.keyboardType) != AccessoryKind.CONTROLLER) null
    else Pad(id, device.name, device.controllerNumber, device.nativeBatteryPercent())
})

@Composable
internal fun ControllerDashboard(launch: (Intent) -> Unit) {
    var open by remember { mutableStateOf(false) }
    SettingRow("Controllers", "Pair a controller, player order, battery and input test") { open = true }
    if (!open) return
    val pads by produceState(emptyList<Pad>()) {
        while (true) {
            value = connectedPads()
            delay(1500)
        }
    }
    var pairing by remember { mutableStateOf<PairingMode?>(null) }
    pairing?.let { mode ->
        PairControllerDialog(mode, launch) { pairing = null }
        return
    }
    var testing by remember { mutableStateOf<Int?>(null) }
    val current = pads.firstOrNull { it.id == testing }
    if (current != null) {
        TestController(current) { testing = null }
        return
    }
    SettingsDialogFrame("Controllers", { open = false }) {
        val first = remember { FocusRequester() }
        LaunchedEffect(pads.map { it.id }) {
            testing = null
            withFrameNanos {}
            first.requestFocusIfAttached()
        }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (pads.isEmpty()) InfoRow("No controllers connected")
            pads.forEachIndexed { index, pad ->
                val battery = pad.battery?.let { "Battery $it%" } ?: "Battery unavailable"
                SettingRow(
                    "P${pad.player}   ${pad.name}", "Connected · $battery", value = "Test inputs",
                    modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                ) { testing = pad.id }
            }
            SettingRow(
                PairingMode.RECLAIM.title, "Bring back a controller you used on another TV",
                modifier = if (pads.isEmpty()) Modifier.focusRequester(first) else Modifier,
            ) { pairing = PairingMode.RECLAIM }
            SettingRow(PairingMode.PICK.title) { pairing = PairingMode.PICK }
            SettingRow("Forget a controller", "Opens Android settings") { launch(SettingsIntents.accessories()) }
            SettingRow("Done") { open = false }
        }
    }
}

private val buttons = mapOf(
    KeyEvent.KEYCODE_BUTTON_A to Offset(.79f, .52f), KeyEvent.KEYCODE_BUTTON_B to Offset(.87f, .38f),
    KeyEvent.KEYCODE_BUTTON_X to Offset(.71f, .38f), KeyEvent.KEYCODE_BUTTON_Y to Offset(.79f, .24f),
    KeyEvent.KEYCODE_DPAD_UP to Offset(.21f, .24f), KeyEvent.KEYCODE_DPAD_DOWN to Offset(.21f, .52f),
    KeyEvent.KEYCODE_DPAD_LEFT to Offset(.13f, .38f), KeyEvent.KEYCODE_DPAD_RIGHT to Offset(.29f, .38f),
    KeyEvent.KEYCODE_BUTTON_L1 to Offset(.19f, .12f), KeyEvent.KEYCODE_BUTTON_R1 to Offset(.81f, .12f),
    KeyEvent.KEYCODE_BUTTON_L2 to Offset(.28f, .08f), KeyEvent.KEYCODE_BUTTON_R2 to Offset(.72f, .08f),
    KeyEvent.KEYCODE_BUTTON_SELECT to Offset(.43f, .39f), KeyEvent.KEYCODE_BUTTON_START to Offset(.57f, .39f),
    KeyEvent.KEYCODE_BUTTON_THUMBL to Offset(.35f, .63f), KeyEvent.KEYCODE_BUTTON_THUMBR to Offset(.65f, .63f),
)

@Composable
private fun TestController(pad: Pad, close: () -> Unit) {
    val focus = remember { FocusRequester() }
    var pressed by remember { mutableStateOf(emptySet<Int>()) }
    var last by remember { mutableStateOf("Press a button on your controller") }
    val accent = LocalAccent.current
    SettingsOverlay(close) {
        LaunchedEffect(Unit) { focus.requestFocusIfAttached() }
        Column(
            Modifier.fillMaxSize().background(OverwatchColors.Deep).focusRequester(focus).onPreviewKeyEvent {
                val event = it.nativeKeyEvent
                if (event.deviceId != pad.id || event.keyCode == KeyEvent.KEYCODE_BACK) return@onPreviewKeyEvent false
                val code = event.keyCode
                if (event.action == KeyEvent.ACTION_DOWN) {
                    last = KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_").removePrefix("BUTTON_")
                    pressed = pressed + code
                } else pressed = pressed - code
                true
            }.focusable(),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Text("P${pad.player}   ${pad.name}", color = OverwatchColors.Text, fontSize = 22.sp)
            Canvas(Modifier.widthIn(max = 560.dp).fillMaxWidth(.8f).fillMaxHeight(.55f)) {
                val w = size.width
                val h = size.height
                val outline = Path().apply {
                    moveTo(.2f*w, .17f*h)
                    lineTo(.8f*w, .17f*h)
                    cubicTo(.97f*w, .17f*h, w, 1.12f*h, .83f*w, .88f*h)
                    lineTo(.7f*w, .72f*h)
                    lineTo(.3f*w, .72f*h)
                    lineTo(.17f*w, .88f*h)
                    cubicTo(0f, 1.12f*h, .03f*w, .17f*h, .2f*w, .17f*h)
                }
                drawPath(outline, OverwatchColors.Muted, style = Stroke(2.dp.toPx()))
                buttons.forEach { (code, point) ->
                    val center = Offset(point.x*w, point.y*h)
                    val radius = minOf(.026f*w, .05f*h)
                    drawCircle(if (code in pressed) accent else OverwatchColors.Card, radius, center)
                    drawCircle(OverwatchColors.Soft, radius, center, style = Stroke(1.dp.toPx()))
                }
            }
            Text(last, color = if (pressed.isEmpty()) OverwatchColors.Soft else accent, fontSize = 20.sp)
            Text("Back to controllers", color = OverwatchColors.Muted, modifier = Modifier.padding(top = 12.dp))
        }
    }
}
