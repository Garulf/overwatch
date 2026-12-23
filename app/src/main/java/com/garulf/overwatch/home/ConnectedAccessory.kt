package com.garulf.overwatch.home

import android.bluetooth.BluetoothClass.Device
import android.view.InputDevice

enum class AccessoryKind(val label: String) {
    REMOTE("Remote"), CONTROLLER("Controller"), HEADPHONES("Headphones"), SPEAKER("Speaker"),
    KEYBOARD("Keyboard"), MOUSE("Mouse"), OTHER("Bluetooth device"),
}

data class ConnectedAccessory(
    val name: String,
    val kind: AccessoryKind,
    val batteryPercent: Int? = null,
    val active: Boolean = false,
)

internal data class PhysicalInput(
    val id: Int,
    val name: String,
    val kind: AccessoryKind,
    val battery: Int?,
)

internal data class AccessoryInfo(
    val address: String,
    val name: String,
    val alias: String?,
    val kind: AccessoryKind,
    val connected: Boolean,
    val canReadBattery: Boolean,
    val inferFromInput: Boolean = true,
)

internal data class AccessoryMatch(val info: AccessoryInfo, val input: PhysicalInput?)

internal fun inputKind(name: String, sources: Int, keyboardType: Int): AccessoryKind = when {
    isTvRemote(name, sources, keyboardType) -> AccessoryKind.REMOTE
    sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
        sources and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK -> AccessoryKind.CONTROLLER
    keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC -> AccessoryKind.KEYBOARD
    sources and InputDevice.SOURCE_MOUSE == InputDevice.SOURCE_MOUSE -> AccessoryKind.MOUSE
    else -> AccessoryKind.OTHER
}

// Android has no public names for these two Bluetooth device classes.
private const val PERIPHERAL_JOYSTICK = 0x0504
private const val PERIPHERAL_GAMEPAD = 0x0508

internal fun accessoryKind(deviceClass: Int?, name: String, audio: Boolean): AccessoryKind = when (deviceClass) {
    Device.AUDIO_VIDEO_LOUDSPEAKER, Device.AUDIO_VIDEO_HIFI_AUDIO, Device.AUDIO_VIDEO_PORTABLE_AUDIO -> AccessoryKind.SPEAKER
    Device.AUDIO_VIDEO_HEADPHONES, Device.AUDIO_VIDEO_HANDSFREE, Device.AUDIO_VIDEO_WEARABLE_HEADSET -> AccessoryKind.HEADPHONES
    Device.PERIPHERAL_KEYBOARD, Device.PERIPHERAL_KEYBOARD_POINTING ->
        if (name.contains("remote", ignoreCase = true)) AccessoryKind.REMOTE else AccessoryKind.KEYBOARD
    Device.PERIPHERAL_POINTING -> AccessoryKind.MOUSE
    PERIPHERAL_JOYSTICK, PERIPHERAL_GAMEPAD -> AccessoryKind.CONTROLLER
    else -> when {
        audio -> AccessoryKind.HEADPHONES
        name.contains("remote", ignoreCase = true) -> AccessoryKind.REMOTE
        name.contains("controller", ignoreCase = true) || name.contains("gamepad", ignoreCase = true) -> AccessoryKind.CONTROLLER
        else -> AccessoryKind.OTHER
    }
}

internal fun List<PhysicalInput>.activeRemote(lastId: Int?): PhysicalInput? {
    val remotes = filter { it.kind == AccessoryKind.REMOTE }
    return remotes.firstOrNull { it.id == lastId } ?: remotes.singleOrNull()
}

private fun String.inputName() = trim().removeSuffix(" Keyboard").lowercase()

internal fun matchAccessories(inputs: List<PhysicalInput>, devices: List<AccessoryInfo>): List<AccessoryMatch> {
    val physical = inputs.groupBy { it.name.inputName() }
    val distinct = devices.sortedByDescending { it.connected }.distinctBy { it.address }
    val byName = distinct.groupBy { it.name.inputName() }
    return distinct.mapNotNull { info ->
        val name = info.name.inputName()
        val candidates = byName.getValue(name)
        val connected = candidates.filter { it.connected }
        val input = physical[name]?.singleOrNull()?.takeIf {
            name.isNotEmpty() && (connected.singleOrNull() ?: candidates.singleOrNull()) == info
        }
        // Classic HID has no public host profile on these TVs. A pairing alone is never a connection.
        if (info.connected || (info.inferFromInput && input != null)) AccessoryMatch(info, input) else null
    }.sortedBy { it.info.address }
}

internal fun List<AccessoryMatch>.displayDevices(activeId: Int?, levels: Map<String, Int>): List<ConnectedAccessory> {
    fun AccessoryMatch.label() = info.alias?.takeIf { it.isNotBlank() } ?: info.name.ifBlank { info.kind.label }
    val groups = groupBy { it.label().lowercase() }
    return map { match ->
        val label = match.label()
        val same = groups.getValue(label.lowercase())
        val input = match.input
        ConnectedAccessory(
            name = if (same.size == 1) label else "$label ${same.indexOf(match) + 1}",
            kind = input?.kind?.takeUnless { it == AccessoryKind.OTHER } ?: match.info.kind,
            batteryPercent = input?.battery ?: levels[match.info.address],
            active = input != null && input.kind == AccessoryKind.REMOTE && input.id == activeId,
        )
    }.sortedWith(compareBy({ it.kind }, { it.name.lowercase() }))
}
