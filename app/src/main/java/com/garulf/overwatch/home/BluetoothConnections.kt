@file:Suppress("MissingPermission")

package com.garulf.overwatch.home

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

internal fun <T> bluetoothOrNull(block: () -> T): T? = try {
    block()
} catch (_: RuntimeException) {
    // Android can turn Bluetooth off or revoke Nearby devices while the panel is open.
    null
}

internal fun Context.connectedGatt(): List<BluetoothDevice> {
    if (!canReadRemoteBattery()) return emptyList()
    return bluetoothOrNull {
        getSystemService(BluetoothManager::class.java)?.getConnectedDevices(BluetoothProfile.GATT)
    }.orEmpty()
}

internal fun gattInfo(devices: List<BluetoothDevice>): List<AccessoryInfo> = devices.mapNotNull { device ->
    bluetoothOrNull {
        AccessoryInfo(device.address, device.name.orEmpty(), null, AccessoryKind.OTHER, true,
            device.bondState == BluetoothDevice.BOND_BONDED)
    }
}

internal fun Context.audioProfiles() = callbackFlow<List<BluetoothProfile>> {
    val adapter = getSystemService(BluetoothManager::class.java)?.adapter
    send(emptyList())
    if (adapter == null || !canReadRemoteBattery()) return@callbackFlow
    val profiles = mutableMapOf<Int, BluetoothProfile>()
    var closed = false
    fun release(id: Int, proxy: BluetoothProfile) {
        bluetoothOrNull { adapter.closeProfileProxy(id, proxy) }
    }
    val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            synchronized(profiles) {
                if (closed) return release(profile, proxy)
                profiles[profile] = proxy
                trySend(profiles.values.toList())
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            synchronized(profiles) {
                profiles.remove(profile)
                trySend(profiles.values.toList())
            }
        }
    }
    val ids = buildList {
        add(BluetoothProfile.A2DP)
        add(BluetoothProfile.HEADSET)
        add(BluetoothProfile.HEARING_AID)
        if (Build.VERSION.SDK_INT >= 33) add(BluetoothProfile.LE_AUDIO)
    }
    ids.forEach { id -> bluetoothOrNull { adapter.getProfileProxy(this@audioProfiles, listener, id) } }
    awaitClose {
        val open = synchronized(profiles) {
            closed = true
            profiles.toMap().also { profiles.clear() }
        }
        open.forEach { (id, proxy) -> release(id, proxy) }
    }
}.conflate()

internal fun Context.accessoryInfo(gatt: List<BluetoothDevice>, profiles: List<BluetoothProfile>): List<AccessoryInfo> {
    if (!canReadRemoteBattery()) return emptyList()
    val audio = profiles.flatMap { bluetoothOrNull { it.connectedDevices }.orEmpty() }.toSet()
    val bonded = bluetoothOrNull { getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices }.orEmpty()
    val hasTransportState = Build.VERSION.SDK_INT >= 36 && Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1
    return (gatt + audio + bonded).distinct().mapNotNull { device ->
        bluetoothOrNull {
            val name = device.name.orEmpty()
            val connected = device in gatt || device in audio || (hasTransportState &&
                (device.isConnected(BluetoothDevice.TRANSPORT_BREDR) || device.isConnected(BluetoothDevice.TRANSPORT_LE)))
            AccessoryInfo(
                address = device.address,
                name = name,
                alias = bluetoothOrNull { device.alias },
                kind = accessoryKind(device.bluetoothClass?.deviceClass, name, device in audio),
                connected = connected,
                canReadBattery = device in gatt && device in bonded,
                inferFromInput = !hasTransportState,
            )
        }
    }
}
