package com.garulf.overwatch.quick

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.garulf.overwatch.ha.HaSession
import com.garulf.overwatch.ha.SceneChoices
import com.garulf.overwatch.ha.sceneChoices
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.sound.LocalUiSounds
import com.garulf.overwatch.ui.sound.UiSound
import com.garulf.overwatch.ui.sound.toggleSound

private const val OWNER_BADGE = "Owner"

@Composable
internal fun QuickSettingsTab(
    lowEffects: Boolean,
    onLowEffects: (Boolean) -> Unit,
    onLaunch: (Intent) -> Unit,
    system: QuickSystemState,
    actions: QuickSystemActions,
    connectionsRequester: FocusRequester,
    pins: QuickPins,
    homeAssistant: HaSession?,
) {
    val devices by system.devices.collectAsStateWithLifecycle(initialValue = emptyList())
    val openDevice = {
        if (SystemLink.ACCESSORIES in system.availableLinks) onLaunch(SystemLink.ACCESSORIES.intent())
        else actions.openDeviceSettings()
    }
    var editing by remember { mutableStateOf(false) }
    var returning by remember { mutableStateOf(false) }
    val editRow = remember { FocusRequester() }
    val showScenes = (editing && pins.canChooseScenes) || pins.order.any { it.startsWith(SCENE_PREFIX) }
    val choices = sceneChoices(homeAssistant.takeIf { showScenes })
    val controls = QuickControls(quickGroups(system, lowEffects, devices), pins.order, choices)
    if (editing && !system.ownerLocked) {
        QuickPinEditor(pins, controls, choices) {
            editing = false
            returning = true
        }
        return
    }
    LaunchedEffect(returning, editing) {
        if (returning || editing) {
            editRow.requestFocusIfAttached()
            returning = false
            editing = false
        }
    }
    @Composable
    fun row(item: QuickItem) {
        QuickItemRow(item, onLowEffects, onLaunch, actions, connectionsRequester, system.ownerLocked, openDevice)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        if (pins.order.isNotEmpty()) QuickSection("Pinned") {
            pins.order.forEach { id ->
                key(id) {
                    val item = controls.items[id]
                    if (item != null) row(item)
                    else ShortcutRow(id, controls, choices, pins.runScene)
                }
            }
        }
        controls.remaining.forEach { group ->
            QuickSection(group.header) {
                group.items.forEach { item -> key(item.rowKey()) { row(item) } }
            }
        }
        QuickSection(null) {
            SystemRow(
                "Edit Quick Access", null, system.ownerLocked, actions.onOwnerLocked, Modifier.focusRequester(editRow),
            ) { editing = true }
        }
    }
}

@Composable
private fun ShortcutRow(id: String, controls: QuickControls, choices: SceneChoices, runScene: (String) -> Unit) {
    val scene = controls.scenes[id]
    val retry = choices.retry?.takeIf { id.startsWith(SCENE_PREFIX) }
    val status = when {
        scene != null && scene.key == choices.pending -> "Sending…"
        scene?.available == true -> "Scene"
        retry != null -> "Retry"
        id.startsWith(SCENE_PREFIX) && choices.loading -> "Loading…"
        else -> "Unavailable"
    }
    val available = scene?.available == true && choices.pending == null
    QuickRow(
        controls.label(id),
        onClick = {
            if (scene != null && available) runScene(scene.key) else retry?.invoke()
        },
        dimmed = !available && retry == null,
        stateLabel = status,
    ) { QuickStatus(status) }
}

private fun QuickItem.rowKey(): Any = when (this) {
    is QuickItem.Device -> device.kind to device.name
    is QuickItem.System -> link
    is QuickItem.Toggle -> toggle
    else -> javaClass
}

@Composable
private fun QuickItemRow(
    item: QuickItem,
    onLowEffects: (Boolean) -> Unit,
    onLaunch: (Intent) -> Unit,
    actions: QuickSystemActions,
    connectionsRequester: FocusRequester,
    ownerLocked: Boolean,
    openDevice: () -> Unit,
) {
    val sounds = LocalUiSounds.current
    val onLocked = {
        sounds.play(UiSound.FAILED_NAV)
        actions.onOwnerLocked()
    }
    when (item) {
        is QuickItem.Device -> AccessoryRow(item.device, ownerLocked, if (ownerLocked) onLocked else openDevice)
        is QuickItem.Volume -> QuickSliderRow(item.label, item.level, actions.setVolume)
        is QuickItem.Toggle -> QuickToggleRow(item.label, item.on, locked = item.locked, onLocked = onLocked, onToggle = { on ->
            sounds.play(toggleSound(on))
            when (item.toggle) {
                QuickToggle.LAUNCHER_SOUNDS -> actions.setUiSounds(on)
                QuickToggle.LOW_EFFECTS -> onLowEffects(on)
                QuickToggle.HIDE_STATUS_BAR -> actions.setStatusBarHidden(on)
            }
        })
        is QuickItem.System -> SystemRow(
            item.label, item.status, item.locked, onLocked,
            modifier = if (item.link == SystemLink.ACCESSORIES) Modifier.focusRequester(connectionsRequester) else Modifier,
        ) { onLaunch(item.link.intent()) }
        is QuickItem.DeviceSettings -> SystemRow(
            item.label, item.status, item.locked, onLocked, Modifier.focusRequester(connectionsRequester), actions.openDeviceSettings,
        )
        QuickItem.LauncherSettings -> QuickRow(item.label, onClick = actions.openLauncherSettings)
    }
}

@Composable
private fun SystemRow(
    label: String,
    status: String?,
    locked: Boolean,
    onLocked: () -> Unit,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
) {
    QuickRow(
        label = label,
        modifier = modifier,
        onClick = if (locked) onLocked else onOpen,
        dimmed = locked,
        stateLabel = if (locked) OWNER_ONLY_STATE else null,
    ) {
        if (locked) QuickStatus(OWNER_BADGE) else status?.let { QuickStatus(it) }
    }
}
