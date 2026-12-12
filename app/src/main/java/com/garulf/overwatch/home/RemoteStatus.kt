package com.garulf.overwatch.home

import android.content.Context
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch

data class RemoteStatus(val connected: Boolean, val batteryPercent: Int? = null)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal fun remoteStatus(context: Context): Flow<RemoteStatus> {
    val input = requireNotNull(context.getSystemService(InputManager::class.java))
    val battery = RemoteBattery(context::canReadRemoteBattery, read = context::readConnectedBattery)
    return callbackFlow {
        val listener = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) { trySend(Unit) }
            override fun onInputDeviceRemoved(deviceId: Int) { trySend(Unit) }
            override fun onInputDeviceChanged(deviceId: Int) { trySend(Unit) }
        }
        input.registerInputDeviceListener(listener, Handler(Looper.getMainLooper()))
        // Android can update a remote's battery without sending an input-device change.
        launch {
            while (true) {
                send(Unit)
                delay(30_000)
            }
        }
        awaitClose { input.unregisterInputDeviceListener(listener) }
    }.conflate().transformLatest {
        val device = input.remote()
        if (device == null) {
            emit(RemoteStatus(false))
        } else {
            val level = device.nativeBatteryPercent() ?: battery.levelFor(device.id, device.name) {
                emit(RemoteStatus(true))
            }
            emit(RemoteStatus(true, level))
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)
}

private fun InputManager.remote(): InputDevice? =
    inputDeviceIds.asSequence().mapNotNull(::getInputDevice).firstOrNull {
        it.isEnabled && it.isExternal && !it.isVirtual && isTvRemote(it.name, it.sources, it.keyboardType)
    }

private fun InputDevice.nativeBatteryPercent(): Int? =
    try {
        val battery = batteryState
        if (battery.isPresent) batteryPercent(battery.capacity) else null
    } catch (_: RuntimeException) {
        null
    }

internal fun isTvRemote(name: String, sources: Int, keyboardType: Int): Boolean {
    // Google TV exposes virtual-remote as an external D-pad even when the physical remote is offline.
    if (name.contains("virtual", ignoreCase = true) || keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC) return false
    if (sources and InputDevice.SOURCE_DPAD != InputDevice.SOURCE_DPAD) return false
    return name.contains("remote", ignoreCase = true) || sources and InputDevice.SOURCE_GAMEPAD != InputDevice.SOURCE_GAMEPAD &&
        sources and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK
}

internal fun batteryPercent(capacity: Float): Int? =
    capacity.takeIf { it in 0f..1f }?.let { (it * 100).roundToInt() }
