package com.garulf.overwatch.home

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch

data class RemoteStatus(val connected: Boolean, val batteryPercent: Int? = null)

private data class Inputs(val physical: List<PhysicalInput>, val gatt: List<BluetoothDevice>)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal class AccessoryMonitor(context: Context, scope: CoroutineScope) {
    private val lastRemote = MutableStateFlow<Int?>(null)
    private val battery = RemoteBattery(context::canReadRemoteBattery, read = context::readConnectedBattery)
    private val inputs = context.inputUpdates().flowOn(Dispatchers.IO)
        .shareIn(scope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), replay = 1)

    fun onKey(device: InputDevice?) {
        if (device != null && device.isPhysicalRemote()) {
            lastRemote.value = device.id
        }
    }

    val controllerConnected = inputs.map { snapshot ->
        snapshot.physical.any { it.kind == AccessoryKind.CONTROLLER }
    }.distinctUntilChanged()

    val remoteStatus: Flow<RemoteStatus> = combine(inputs, lastRemote) { snapshot, last ->
        val input = snapshot.physical.activeRemote(last)
        val info = if (input != null && input.battery == null) {
            matchAccessories(snapshot.physical, gattInfo(snapshot.gatt))
                .firstOrNull { it.input == input && it.info.canReadBattery }?.info
        } else null
        Triple(input, info, snapshot.physical.any { it.kind == AccessoryKind.REMOTE })
    }.transformLatest { (input, info, connected) ->
        if (input == null) {
            emit(RemoteStatus(connected))
        } else {
            val level = input.battery ?: info?.let {
                emit(RemoteStatus(true, battery.cachedLevels()[it.address]))
                battery.levelFor(it.address)
            }
            emit(RemoteStatus(true, level))
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    val devices: Flow<List<ConnectedAccessory>> = combine(inputs, context.audioProfiles()) { snapshot, profiles ->
        val matches = matchAccessories(snapshot.physical, context.accessoryInfo(snapshot.gatt, profiles))
        snapshot.physical to matches
    }.transformLatest { (physical, matches) ->
        emit(Triple(physical, matches, battery.cachedLevels()))
        for ((info, input) in matches) {
            if (!info.canReadBattery || input?.battery != null) continue
            battery.levelFor(info.address)
            emit(Triple(physical, matches, battery.cachedLevels()))
        }
    }.combine(lastRemote) { (physical, matches, levels), last ->
        matches.displayDevices(physical.activeRemote(last)?.id, levels)
    }.distinctUntilChanged().flowOn(Dispatchers.IO)
}

internal fun InputDevice.isPhysical() = isEnabled && isExternal && !isVirtual

private fun InputDevice.isPhysicalRemote() = isPhysical() && isTvRemote(name, sources, keyboardType)

internal fun Context.physicalRemoteIds(): Set<Int> {
    val input = getSystemService(InputManager::class.java) ?: return emptySet()
    return input.inputDeviceIds.filterTo(mutableSetOf()) { input.getInputDevice(it)?.isPhysicalRemote() == true }
}

private fun Context.inputUpdates(): Flow<Inputs> {
    val input = requireNotNull(getSystemService(InputManager::class.java))
    return callbackFlow {
        val listener = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) { trySend(Unit) }
            override fun onInputDeviceRemoved(deviceId: Int) { trySend(Unit) }
            override fun onInputDeviceChanged(deviceId: Int) { trySend(Unit) }
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { trySend(Unit) }
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        ContextCompat.registerReceiver(this@inputUpdates, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        input.registerInputDeviceListener(listener, Handler(Looper.getMainLooper()))
        launch {
            while (true) {
                send(Unit)
                delay(30_000)
            }
        }
        awaitClose {
            input.unregisterInputDeviceListener(listener)
            unregisterReceiver(receiver)
        }
    }.conflate().map {
        val physical = input.inputDeviceIds.asIterable().mapNotNull { id ->
            val device = input.getInputDevice(id)?.takeIf { it.isPhysical() } ?: return@mapNotNull null
            val kind = inputKind(device.name, device.sources, device.keyboardType)
            PhysicalInput(id, device.name, kind, device.nativeBatteryPercent())
        }
        Inputs(physical, connectedGatt())
    }
}

internal fun InputDevice.nativeBatteryPercent(): Int? =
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
