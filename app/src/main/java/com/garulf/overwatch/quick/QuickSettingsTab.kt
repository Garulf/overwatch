package com.garulf.overwatch.quick

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.garulf.overwatch.ui.sound.LocalUiSounds
import com.garulf.overwatch.ui.sound.UiSound
import com.garulf.overwatch.ui.sound.toggleSound

private const val OWNER_BADGE = "Owner"
private const val VOLUME_LABEL = "Volume"

@Composable
internal fun QuickSettingsTab(
    lowEffects: Boolean,
    onLowEffects: (Boolean) -> Unit,
    onLaunch: (Intent) -> Unit,
    system: QuickSystemState,
    actions: QuickSystemActions,
    connectionsRequester: FocusRequester,
) {
    val devices by system.devices.collectAsStateWithLifecycle(initialValue = emptyList())
    val openDevice = {
        if (SystemLink.ACCESSORIES in system.availableLinks) onLaunch(SystemLink.ACCESSORIES.intent())
        else actions.openDeviceSettings()
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        quickGroups(system, lowEffects, devices).forEach { group ->
            QuickSection(group.header) {
                group.items.forEach { item ->
                    key(item.rowKey()) {
                        QuickItemRow(item, onLowEffects, onLaunch, actions, connectionsRequester, system.ownerLocked, openDevice)
                    }
                }
            }
        }
    }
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
        is QuickItem.Volume -> QuickSliderRow(VOLUME_LABEL, item.level, actions.setVolume)
        is QuickItem.Toggle -> QuickToggleRow(item.toggle.label, item.on, locked = item.locked, onLocked = onLocked, onToggle = { on ->
            sounds.play(toggleSound(on))
            when (item.toggle) {
                QuickToggle.LAUNCHER_SOUNDS -> actions.setUiSounds(on)
                QuickToggle.LOW_EFFECTS -> onLowEffects(on)
                QuickToggle.HIDE_STATUS_BAR -> actions.setStatusBarHidden(on)
            }
        })
        is QuickItem.System -> SystemRow(
            item.link.label, item.status, item.locked, onLocked,
            modifier = if (item.link == SystemLink.ACCESSORIES) Modifier.focusRequester(connectionsRequester) else Modifier,
        ) { onLaunch(item.link.intent()) }
        is QuickItem.DeviceSettings -> SystemRow(
            "Device settings", item.status, item.locked, onLocked, Modifier.focusRequester(connectionsRequester), actions.openDeviceSettings,
        )
        QuickItem.LauncherSettings -> QuickRow(LAUNCHER_SETTINGS_LABEL, onClick = actions.openLauncherSettings)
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
