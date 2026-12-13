package com.garulf.overwatch.quick

import android.content.Intent
import com.garulf.overwatch.home.AccessoryKind
import com.garulf.overwatch.home.ConnectedAccessory
import com.garulf.overwatch.home.NetworkKind
import com.garulf.overwatch.home.RemoteStatus
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

const val OWNER_ONLY_MESSAGE = "Only the owner can change system settings"
const val OWNER_ONLY_STATE = "Owner only"

data class VolumeLevel(val index: Int, val max: Int) {
    val percent: Int get() = if (max <= 0) 0 else (index * 100f / max).roundToInt()
}

data class QuickSystemState(
    val volume: VolumeLevel? = null,
    val network: NetworkKind? = null,
    val remote: RemoteStatus? = null,
    val devices: Flow<List<ConnectedAccessory>> = emptyFlow(),
    val uiSounds: Boolean = true,
    val ownerLocked: Boolean = false,
    val availableLinks: Set<SystemLink> = SystemLink.entries.toSet(),
    val statusBarHidden: Boolean? = null,
)

class QuickSystemActions(
    val setVolume: (Int) -> Unit = {},
    val setUiSounds: (Boolean) -> Unit = {},
    val openLauncherSettings: () -> Unit = {},
    val openDeviceSettings: () -> Unit = {},
    val onOwnerLocked: () -> Unit = {},
    val setStatusBarHidden: (Boolean) -> Unit = {},
)

enum class SystemLink(val label: String, val intent: () -> Intent) {
    SOUND("Sound output", SettingsIntents::sound),
    DISPLAY("Display", SettingsIntents::display),
    SCREENSAVER("Screensaver", SettingsIntents::screensaver),
    NETWORK("Network", SettingsIntents::wifi),
    ACCESSORIES("Accessories", SettingsIntents::accessories),
    ALL_SETTINGS("All Android settings", SettingsIntents::all),
}

enum class QuickToggle(val label: String) {
    LAUNCHER_SOUNDS("Launcher sounds"),
    LOW_EFFECTS("Low effects"),
    HIDE_STATUS_BAR("Hide status bar"),
}

sealed interface QuickItem {
    data class Device(val device: ConnectedAccessory) : QuickItem
    data class Volume(val level: VolumeLevel) : QuickItem
    data class Toggle(val toggle: QuickToggle, val on: Boolean) : QuickItem
    data class System(val link: SystemLink, val status: String?, val locked: Boolean) : QuickItem
    data class DeviceSettings(val status: String?, val locked: Boolean) : QuickItem
    data object LauncherSettings : QuickItem
}

data class QuickGroup(val header: String, val items: List<QuickItem>)

const val LAUNCHER_SETTINGS_LABEL = "Overwatch settings"

fun quickGroups(
    state: QuickSystemState,
    lowEffects: Boolean,
    devices: List<ConnectedAccessory> = emptyList(),
): List<QuickGroup> {
    fun system(link: SystemLink, status: String? = null) =
        if (link in state.availableLinks) QuickItem.System(link, status, state.ownerLocked) else null
    val remote = state.remote?.takeUnless { devices.any { it.kind == AccessoryKind.REMOTE } }?.let(::remoteLabel)
    return listOf(
        QuickGroup(
            "Audio",
            listOfNotNull(
                state.volume?.let(QuickItem::Volume),
                system(SystemLink.SOUND),
                QuickItem.Toggle(QuickToggle.LAUNCHER_SOUNDS, state.uiSounds),
            ),
        ),
        QuickGroup(
            "Display",
            listOfNotNull(
                system(SystemLink.DISPLAY),
                system(SystemLink.SCREENSAVER),
                QuickItem.Toggle(QuickToggle.LOW_EFFECTS, lowEffects),
                state.statusBarHidden?.let { QuickItem.Toggle(QuickToggle.HIDE_STATUS_BAR, it) },
            ),
        ),
        QuickGroup(
            "Connections",
            buildList {
                system(SystemLink.NETWORK, state.network?.let(::networkLabel))?.let { add(it) }
                devices.mapTo(this, QuickItem::Device)
                add(system(SystemLink.ACCESSORIES, remote) ?: QuickItem.DeviceSettings(remote, state.ownerLocked))
            },
        ),
        QuickGroup("System", listOfNotNull(QuickItem.LauncherSettings, system(SystemLink.ALL_SETTINGS))),
    )
}

fun ownerLocked(active: ProfileId, profiles: List<Profile>): Boolean =
    !active.isOwner && profiles.firstOrNull { it.id.isOwner }?.hasPin != false

fun networkLabel(kind: NetworkKind): String = when (kind) {
    NetworkKind.WIFI -> "Wi-Fi"
    NetworkKind.ETHERNET -> "Ethernet"
    NetworkKind.NONE -> "Offline"
}

fun remoteLabel(remote: RemoteStatus): String = when {
    !remote.connected -> "Remote off"
    remote.batteryPercent != null -> "Remote ${remote.batteryPercent}%"
    else -> "Remote on"
}
