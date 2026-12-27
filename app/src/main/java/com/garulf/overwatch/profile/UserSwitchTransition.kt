package com.garulf.overwatch.profile

import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.SystemClock
import android.os.UserManager
import android.provider.Settings
import android.util.Log
import com.garulf.overwatch.home.physicalRemoteIds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val SWITCH_TIMEOUT_MS = 15_000L
private const val SETTLE_MS = 2_000L

internal data class UserSwitch(val started: Long, val previousRemotes: Set<Int>? = null) {
    val reconnecting get() = previousRemotes != null

    fun remaining(now: Long): Long {
        val age = now - started
        return if (age in 0 until SWITCH_TIMEOUT_MS) SWITCH_TIMEOUT_MS - age else 0
    }
}

internal class UserSwitchTransition(
    private val context: Context,
    private val now: () -> Long = SystemClock::elapsedRealtime,
    private val readInputs: () -> RemoteInputs? = { context.remoteInputs() },
) {
    private val pending by lazy { context.getSharedPreferences("user_switch", Context.MODE_PRIVATE) }
    private val current = MutableStateFlow<UserSwitch?>(null)
    val state = current.asStateFlow()
    private val lastArrival by lazy { MutableStateFlow(pending.getLong("started", 0)) }

    /** Changes each time this user is switched to, and keeps its value when the process restarts. */
    val arrival: StateFlow<Long> get() = lastArrival

    // Only the foreground user can reliably check the adapter before Android switches.
    // Null skips the reconnect phase. An empty array waits for Bluetooth alone.
    fun depart(): IntArray? {
        current.value = UserSwitch(now())
        return readInputs()?.takeIf { it.bluetoothOn }?.remotes?.toIntArray()
    }

    fun cancelDeparture() {
        val switch = current.value ?: return
        if (!switch.reconnecting) current.compareAndSet(switch, null)
    }

    // The target can lose its process between the admin service unbinding and Home starting.
    fun expectArrival(previousRemotes: IntArray?) {
        val started = now()
        val ids = previousRemotes?.mapTo(mutableSetOf()) { it.toString() }
        pending.edit().putStringSet("remotes", ids).putInt("boot", bootCount())
            .putLong("started", started).commit()
        lastArrival.value = started
    }

    fun onResume() {
        if (!pending.contains("remotes") || context.getSystemService(UserManager::class.java)?.isUserForeground != true) return
        val switch = UserSwitch(
            pending.getLong("started", 0),
            pending.getStringSet("remotes", null).orEmpty().mapTo(mutableSetOf()) { it.toInt() },
        )
        val sameBoot = pending.getInt("boot", -1) == bootCount()
        pending.edit().remove("remotes").apply()
        if (sameBoot && switch.remaining(now()) > 0) current.value = switch
    }

    private fun bootCount() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

    suspend fun monitor(io: CoroutineDispatcher = Dispatchers.IO) {
        state.collectLatest { switch ->
            if (switch == null) return@collectLatest
            val remaining = switch.remaining(now())
            val previous = switch.previousRemotes
            if (previous == null) {
                delay(remaining)
            } else {
                withTimeoutOrNull(remaining) {
                    withContext(io) { waitForRemote(previous) }
                }
            }
            current.compareAndSet(switch, null)
        }
    }

    private suspend fun waitForRemote(previous: Set<Int>) {
        val ready = RemoteRecovery(previous)
        val start = now()
        while (true) {
            val inputs = readInputs() ?: return
            if (ready.check(inputs, now() - start)) return
            delay(150)
        }
    }
}

internal data class RemoteInputs(val bluetoothOn: Boolean, val remotes: Set<Int>)

private fun Context.remoteInputs(): RemoteInputs? = try {
    val adapter = getSystemService(BluetoothManager::class.java)?.adapter
    RemoteInputs(adapter?.isEnabled == true, physicalRemoteIds())
} catch (failure: RuntimeException) {
    Log.w("UserSwitch", "Could not read remote status", failure)
    null
}

internal class RemoteRecovery(private val previous: Set<Int>) {
    private var disconnected = false

    fun check(inputs: RemoteInputs, elapsed: Long): Boolean {
        if (!inputs.bluetoothOn || previous.isNotEmpty() && inputs.remotes.isEmpty()) {
            disconnected = true
            return false
        }
        // Home can resume before Bluetooth starts cycling, or after the entire restart.
        return disconnected || inputs.remotes.any { it !in previous } || elapsed >= SETTLE_MS
    }
}
