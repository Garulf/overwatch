package com.garulf.overwatch.home

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

private val BATTERY_SERVICE = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
private val BATTERY_LEVEL = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")

internal fun Context.canReadRemoteBattery(): Boolean =
    checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

internal fun matchingRemote(inputName: String, deviceNames: List<String?>): Int? {
    // The Onn input device is "Onn-Remote Keyboard", while its paired BLE name is "Onn-Remote".
    val name = inputName.trim().removeSuffix(" Keyboard")
    if (name.isBlank()) return null
    return deviceNames.indices.singleOrNull { name.equals(deviceNames[it]?.trim(), ignoreCase = true) }
}

internal fun remoteBatteryLevel(bytes: ByteArray?): Int? =
    bytes?.singleOrNull()?.toInt()?.takeIf { it in 0..100 }

internal class RemoteBattery(
    private val allowed: () -> Boolean,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
    private val read: suspend (String) -> Int?,
) {
    private val mutex = Mutex()
    private var deviceId: Int? = null
    private var level: Int? = null
    private var nextRead = 0L

    suspend fun levelFor(id: Int, name: String, onConnecting: suspend () -> Unit = {}): Int? = mutex.withLock {
        if (!allowed()) {
            deviceId = null
            return null
        }
        if (deviceId == id && clock() < nextRead) return level
        if (deviceId != id) onConnecting()
        val reading = read(name)
        deviceId = id
        level = reading
        nextRead = clock() + if (reading == null) 60_000L else 600_000L
        reading
    }
}

@SuppressLint("MissingPermission")
internal suspend fun Context.readConnectedBattery(inputName: String): Int? {
    if (!canReadRemoteBattery()) return null
    return try {
        val manager = getSystemService(BluetoothManager::class.java) ?: return null
        val paired = manager.getConnectedDevices(BluetoothProfile.GATT).filter { it.bondState == BluetoothDevice.BOND_BONDED }
        val index = matchingRemote(inputName, paired.map { it.name }) ?: return null
        val result = CompletableDeferred<Int?>()
        val callback = BatteryCallback(result)
        val gatt = paired[index].connectGatt(this, false, callback, BluetoothDevice.TRANSPORT_LE) ?: return null
        try {
            withTimeoutOrNull(6_000) { result.await() }
        } finally {
            result.cancel()
            gatt.close()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: RuntimeException) {
        // The radio or permission can disappear between discovery and the read.
        null
    }
}

@SuppressLint("MissingPermission")
private class BatteryCallback(private val result: CompletableDeferred<Int?>) : BluetoothGattCallback() {
    private fun request(operation: () -> Boolean) {
        if (!result.isActive) return
        if (!runCatching(operation).getOrDefault(false)) result.complete(null)
    }

    override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
        if (status != BluetoothGatt.GATT_SUCCESS || newState == BluetoothProfile.STATE_DISCONNECTED) {
            result.complete(null)
        } else if (newState == BluetoothProfile.STATE_CONNECTED) {
            request { gatt.discoverServices() }
        }
    }

    override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
        request {
            if (status != BluetoothGatt.GATT_SUCCESS) return@request false
            val level = gatt.getService(BATTERY_SERVICE)?.getCharacteristic(BATTERY_LEVEL) ?: return@request false
            if (level.properties and BluetoothGattCharacteristic.PROPERTY_READ == 0) return@request false
            gatt.readCharacteristic(level)
        }
    }

    override fun onCharacteristicRead(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray,
        status: Int,
    ) {
        if (characteristic.uuid == BATTERY_LEVEL) {
            result.complete(if (status == BluetoothGatt.GATT_SUCCESS) remoteBatteryLevel(value) else null)
        }
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
        onCharacteristicRead(gatt, characteristic, characteristic.value ?: byteArrayOf(), status)
    }
}
