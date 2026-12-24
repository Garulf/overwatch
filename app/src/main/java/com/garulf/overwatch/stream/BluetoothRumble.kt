@file:Suppress("MissingPermission")

package com.garulf.overwatch.stream

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import android.os.Handler
import android.util.Log
import android.view.InputDevice
import com.garulf.overwatch.home.bluetoothOrNull
import com.garulf.overwatch.home.canReadRemoteBattery
import java.lang.reflect.Method
import java.util.concurrent.Executors
import org.lsposed.hiddenapibypass.HiddenApiBypass

private const val TAG = "BluetoothRumble"

/** BluetoothProfile.HID_HOST, which the SDK leaves out. */
private const val HID_HOST = 4

/**
 * Sends rumble straight to Xbox pads over Bluetooth. Android 14 and older can restart the whole TV when rumble goes
 * through the system's input service, and this never touches it. Main thread only.
 */
internal class BluetoothRumble(private val context: Context, private val main: Handler) {
    private val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val worker = Executors.newSingleThreadExecutor()
    private val pads = Pads()
    private val refused = mutableSetOf<Int>()
    private var hidHost: BluetoothProfile? = null
    private var closed = false

    private val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (closed) release(proxy) else hidHost = proxy
        }

        override fun onServiceDisconnected(profile: Int) {
            hidHost = null
        }
    }

    fun open() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        if (!context.canReadRemoteBattery()) {
            Log.i(TAG, "Nearby devices isn't allowed, so rumble goes through Android")
            return
        }
        bluetoothOrNull { adapter?.getProfileProxy(context, listener, HID_HOST) }
    }

    /** Returns false when this controller can't be reached this way. [onFailed] runs if sending fails later. */
    fun send(deviceId: Int, level: RumbleLevel, onFailed: () -> Unit): Boolean {
        val host = hidHost ?: return false
        if (closed || deviceId in refused) return false
        val device = InputDevice.getDevice(deviceId) ?: return false
        if (!isBluetoothXboxPad(device.vendorId, device.productId)) return false
        worker.execute {
            if (!pads.deliver(host, device, xboxRumbleReport(level))) {
                main.post {
                    refused += deviceId
                    onFailed()
                }
            }
        }
        return true
    }

    /** Lets rumble that is already on its way out finish first. */
    fun close() {
        closed = true
        val host = hidHost
        hidHost = null
        if (host != null) worker.execute { release(host) }
        worker.shutdown()
    }

    private fun release(host: BluetoothProfile) {
        bluetoothOrNull { adapter?.closeProfileProxy(HID_HOST, host) }
    }

    /** Used only on the worker thread. */
    private class Pads {
        private val known = mutableMapOf<Int, BluetoothDevice>()
        private var sendData: Method? = null

        fun deliver(host: BluetoothProfile, device: InputDevice, report: String): Boolean = try {
            val pad = known[device.id] ?: find(host, device)?.also {
                known[device.id] = it
                Log.i(TAG, "Rumble for ${device.name} goes over Bluetooth")
            }
            val sent = pad != null && sender(host).invoke(host, pad, report) == true
            if (!sent) Log.w(TAG, "Bluetooth refused rumble for ${device.name}, so it goes through Android")
            sent
        } catch (e: Exception) {
            unavailable(e)
        } catch (e: LinkageError) {
            unavailable(e)
        }

        private fun find(host: BluetoothProfile, device: InputDevice): BluetoothDevice? {
            val address = HiddenApiBypass.invoke(InputDevice::class.java, device, "getBluetoothAddress") as? String
            return host.connectedDevices.firstOrNull { it.address.equals(address, ignoreCase = true) }
        }

        private fun sender(host: BluetoothProfile): Method = sendData ?: HiddenApiBypass.getDeclaredMethod(
            host.javaClass, "sendData", BluetoothDevice::class.java, String::class.java,
        ).also { sendData = it }

        private fun unavailable(cause: Throwable): Boolean {
            Log.w(TAG, "Rumble over Bluetooth isn't available, so it goes through Android", cause)
            return false
        }
    }
}
