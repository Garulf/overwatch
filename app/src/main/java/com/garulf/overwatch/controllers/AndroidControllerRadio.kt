@file:Suppress("MissingPermission")

package com.garulf.overwatch.controllers

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.garulf.overwatch.home.AccessoryKind
import com.garulf.overwatch.home.accessoryKind
import com.garulf.overwatch.home.bluetoothOrNull
import com.garulf.overwatch.home.inputKind
import com.garulf.overwatch.home.isPhysical
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.lsposed.hiddenapibypass.HiddenApiBypass

private const val TAG = "ControllerRadio"

private val ROUND_LIMIT = 20.seconds

internal val PAIRING_PERMISSIONS = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)

internal fun Context.canPairControllers(): Boolean =
    PAIRING_PERMISSIONS.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

internal class AndroidControllerRadio(private val context: Context) : ControllerRadio {
    private val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter

    /** Bonding needs the scanned object: one rebuilt from its address loses the Low Energy address type. */
    private val scanned = mutableMapOf<String, BluetoothDevice>()

    override val isOn: Boolean get() = bluetoothOrNull { adapter?.isEnabled } == true

    override fun discover(): Flow<NearbyDevice> = callbackFlow {
        var started = false
        val receiver = onBroadcast { intent ->
            when (intent.action) {
                BluetoothAdapter.ACTION_DISCOVERY_STARTED -> started = true
                // The end of someone else's round can arrive before ours starts.
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> if (started) close()
                else -> intent.device()?.let { device ->
                    scanned[device.address] = device
                    device.describe(intent.getStringExtra(BluetoothDevice.EXTRA_NAME))?.let { trySend(it) }
                }
            }
        }
        context.listen(
            receiver,
            BluetoothAdapter.ACTION_DISCOVERY_STARTED,
            BluetoothAdapter.ACTION_DISCOVERY_FINISHED,
            BluetoothDevice.ACTION_FOUND,
            BluetoothDevice.ACTION_NAME_CHANGED,
        )
        if (bluetoothOrNull { adapter?.startDiscovery() } != true) close()
        val limit = launch {
            delay(ROUND_LIMIT)
            this@callbackFlow.close()
        }
        awaitClose {
            limit.cancel()
            context.unregisterReceiver(receiver)
            bluetoothOrNull { adapter?.cancelDiscovery() }
        }
    }

    override suspend fun bond(address: String): Boolean {
        val device = deviceAt(address) ?: return false
        return settledBond(address) {
            when (bluetoothOrNull { device.bondState }) {
                BluetoothDevice.BOND_BONDED -> trySend(true)
                BluetoothDevice.BOND_BONDING -> Unit
                else -> if (bluetoothOrNull { device.createBond() } != true) trySend(false)
            }
        }
    }

    override suspend fun forget(address: String): Boolean {
        val device = deviceAt(address) ?: return false
        val stillBonded = settledBond(address) {
            when {
                bluetoothOrNull { device.bondState } == BluetoothDevice.BOND_NONE -> trySend(false)
                !device.removeBond() -> trySend(true)
            }
        }
        return !stillBonded
    }

    private fun deviceAt(address: String): BluetoothDevice? =
        scanned[address] ?: bluetoothOrNull { adapter?.getRemoteDevice(address) }

    /** Runs [request], then waits until the device is either bonded (true) or not (false). */
    private suspend fun settledBond(address: String, request: ProducerScope<Boolean>.() -> Unit): Boolean =
        callbackFlow<Boolean> {
            val receiver = onBroadcast { intent ->
                if (intent.device()?.address != address) return@onBroadcast
                when (intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)) {
                    BluetoothDevice.BOND_BONDED -> trySend(true)
                    BluetoothDevice.BOND_NONE -> trySend(false)
                }
            }
            context.listen(receiver, BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            request()
            awaitClose { context.unregisterReceiver(receiver) }
        }.first()

    override val connectedControllers: Flow<Set<Int>> = callbackFlow<Set<Int>> {
        val input = requireNotNull(context.getSystemService(InputManager::class.java))
        fun report() {
            trySend(input.inputDeviceIds.filterTo(mutableSetOf()) { id ->
                val device = input.getInputDevice(id)
                device != null && device.isPhysical() &&
                    inputKind(device.name, device.sources, device.keyboardType) == AccessoryKind.CONTROLLER
            })
        }
        val listener = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) = report()
            override fun onInputDeviceRemoved(deviceId: Int) = report()
            override fun onInputDeviceChanged(deviceId: Int) = report()
        }
        input.registerInputDeviceListener(listener, Handler(Looper.getMainLooper()))
        report()
        awaitClose { input.unregisterInputDeviceListener(listener) }
    }.distinctUntilChanged()
}

/** The SDK hides removeBond, though Android only asks for the Nearby devices permission. */
private fun BluetoothDevice.removeBond(): Boolean = try {
    (HiddenApiBypass.invoke(BluetoothDevice::class.java, this, "removeBond") == true)
        .also { Log.i(TAG, if (it) "Removing the old pairing" else "Android refused to remove the old pairing") }
} catch (e: Exception) {
    removalUnavailable(e)
} catch (e: LinkageError) {
    removalUnavailable(e)
}

private fun removalUnavailable(cause: Throwable): Boolean {
    Log.w(TAG, "Overwatch can't remove pairings on this TV", cause)
    return false
}

private fun BluetoothDevice.describe(scannedName: String?): NearbyDevice? = bluetoothOrNull {
    val label = name ?: scannedName.orEmpty()
    NearbyDevice(
        address = address,
        name = label,
        kind = accessoryKind(bluetoothClass?.deviceClass, label, audio = false),
        known = bondState == BluetoothDevice.BOND_BONDED,
    )
}

private fun Intent.device(): BluetoothDevice? =
    IntentCompat.getParcelableExtra(this, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)

private fun onBroadcast(handle: (Intent) -> Unit) = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = handle(intent)
}

private fun Context.listen(receiver: BroadcastReceiver, vararg actions: String) {
    val filter = IntentFilter().apply { actions.forEach { addAction(it) } }
    ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
}
