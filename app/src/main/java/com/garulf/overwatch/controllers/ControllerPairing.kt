package com.garulf.overwatch.controllers

import com.garulf.overwatch.home.AccessoryKind
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal const val SEARCH_ROUNDS = 5
internal val FORGET_TIMEOUT = 10.seconds
internal val BOND_TIMEOUT = 60.seconds
internal val CONNECT_TIMEOUT = 15.seconds

internal data class NearbyDevice(
    val address: String,
    val name: String,
    val kind: AccessoryKind,
    val known: Boolean = false,
) {
    val isKnownController: Boolean get() = known && kind == AccessoryKind.CONTROLLER
}

internal interface ControllerRadio {
    val isOn: Boolean

    /** One round of discovery. It completes when the round ends and stops when the collector goes away. */
    fun discover(): Flow<NearbyDevice>

    suspend fun bond(address: String): Boolean

    /** Returns true once this TV no longer has a pairing for the device. */
    suspend fun forget(address: String): Boolean

    /** Input device ids, which Android hands out anew on every connection. */
    val connectedControllers: Flow<Set<Int>>
}

internal enum class PairPhase { PAIRING, CONNECTING, CONNECTED, WAITING, FAILED }

internal data class PairAttempt(val device: NearbyDevice, val phase: PairPhase)

internal data class PairingState(
    val devices: List<NearbyDevice> = emptyList(),
    val searching: Boolean = false,
    val bluetoothOn: Boolean = true,
    val attempt: PairAttempt? = null,
)

internal enum class PairingMode {
    PICK,

    /** Pairs the first controller this TV already knows by itself, once. */
    RECLAIM,
}

internal class ControllerPairing(
    private val radio: ControllerRadio,
    private val scope: CoroutineScope,
    mode: PairingMode = PairingMode.PICK,
) {
    private var reclaiming = mode == PairingMode.RECLAIM
    private val current = MutableStateFlow(PairingState())
    val state: StateFlow<PairingState> = current.asStateFlow()
    private var searchJob: Job? = null
    private var attemptJob: Job? = null

    fun search() {
        attemptJob?.cancel()
        val previous = searchJob
        searchJob = scope.launch {
            previous?.cancelAndJoin()
            current.value = PairingState(searching = radio.isOn, bluetoothOn = radio.isOn)
            if (!radio.isOn) return@launch
            repeat(SEARCH_ROUNDS) {
                val returning = radio.discover().onEach(::add).firstOrNull { reclaiming && it.isKnownController }
                if (returning != null) {
                    pair(returning)
                    return@launch
                }
            }
            current.update { it.copy(searching = false) }
        }
    }

    fun pauseSearch() {
        searchJob?.cancel()
        current.update { it.copy(searching = false) }
    }

    fun pair(device: NearbyDevice) {
        reclaiming = false
        val search = searchJob
        val previous = attemptJob
        attemptJob = scope.launch {
            previous?.cancelAndJoin()
            // Bonding fails on many chips while discovery is still running.
            search?.cancelAndJoin()
            current.update { it.copy(searching = false) }
            connect(device)
        }
    }

    private suspend fun connect(picked: NearbyDevice) = coroutineScope {
        var device = picked
        fun enter(phase: PairPhase) = current.update { it.copy(attempt = PairAttempt(device, phase)) }
        enter(PairPhase.PAIRING)
        val before = radio.connectedControllers.first()
        if (picked.isKnownController && forget(picked)) {
            device = picked.copy(known = false)
            enter(PairPhase.PAIRING)
        }
        val arrival = async { radio.connectedControllers.first { (it - before).isNotEmpty() } }
        val bonded = withTimeoutOrNull(BOND_TIMEOUT) { radio.bond(device.address) } == true
        if (!bonded && !arrival.isCompleted) {
            arrival.cancel()
            enter(PairPhase.FAILED)
            return@coroutineScope
        }
        if (!arrival.isCompleted) enter(PairPhase.CONNECTING)
        // A normal app can't open the connection itself, so the controller has to.
        if (withTimeoutOrNull(CONNECT_TIMEOUT) { arrival.await() } == null) {
            enter(PairPhase.WAITING)
            arrival.await()
        }
        enter(PairPhase.CONNECTED)
    }

    /** Android won't pair again on top of an old pairing, even one the controller has already dropped. */
    private suspend fun forget(device: NearbyDevice): Boolean =
        withTimeoutOrNull(FORGET_TIMEOUT) { radio.forget(device.address) } == true

    private fun add(found: NearbyDevice) = current.update { state ->
        val index = state.devices.indexOfFirst { it.address == found.address }
        state.copy(
            devices = if (index < 0) state.devices + found
            else state.devices.toMutableList().also { it[index] = found },
        )
    }
}
