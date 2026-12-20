package com.garulf.overwatch.gamestream

import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TAG = "PairingFlow"
private const val FALLBACK_HOST_NAME = "your PC"
private const val PIN_WAIT_MS = 180_000L
private const val PIN_WAIT_SLACK_MS = 10_000L

sealed interface PairingState {
    data object Idle : PairingState
    data object Connecting : PairingState
    data class ShowPin(val pin: String, val hostName: String) : PairingState
    data class Paired(val hostName: String) : PairingState
    data class Failed(val message: String) : PairingState
}

class PairingFlow(
    private val pairing: GameStreamPairing,
    private val store: PairingStore,
    private val host: GameHost,
    private val updateHost: suspend ((GameHostConfig?) -> GameHostConfig?) -> Unit,
    private val scope: CoroutineScope,
    private val newPin: () -> String = ::newPin,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    private val mutableState = MutableStateFlow<PairingState>(PairingState.Idle)
    val state: StateFlow<PairingState> = mutableState.asStateFlow()

    private val changes = Mutex()
    private var job: Job? = null

    fun start() {
        job?.cancel()
        mutableState.value = PairingState.Connecting
        job = scope.launch { guarded { run() } }
    }

    fun cancel() {
        job?.cancel()
        job = null
        mutableState.value = PairingState.Idle
    }

    fun forget(): Job {
        cancel()
        return scope.launch { guarded { changes.withLock { forgetPairing() } } }
    }

    suspend fun setAddress(address: String) = changes.withLock {
        val wanted = address.trim()
        val current = host.config.value
        if (current?.address == wanted) return@withLock
        cancel()
        val saved = store.saved(wanted)
        if (wanted.isEmpty()) forgetPairing() else store.park(current)
        updateHost { saved?.config ?: wanted.takeIf { it.isNotEmpty() }?.let { GameHostConfig(it) } }
        if (saved != null) {
            store.savePairing(Pairing(requireNotNull(saved.config.uniqueId), saved.certificate))
        }
    }

    private suspend fun forgetPairing() {
        host.forgetApps()
        store.clearPairing()
    }

    private suspend fun run() {
        val config = host.config.value
        if (config == null) {
            mutableState.value = PairingState.Failed(failedCopy(FALLBACK_HOST_NAME))
            return
        }
        val name = config.displayName()
        val pin = newPin()
        mutableState.value = PairingState.ShowPin(pin, name)
        val shownAt = clock()
        mutableState.value = when (val result = pairing.pair(config, pin)) {
            is PairResult.Paired -> {
                changes.withLock {
                    if (host.config.value?.address != config.address) return
                    complete(result)
                }
                PairingState.Paired(result.info.hostname.ifEmpty { name })
            }
            PairResult.WrongPin -> PairingState.Failed("Wrong PIN. Try again.")
            PairResult.AlreadyInProgress -> PairingState.Failed("$name is already pairing with another device.")
            PairResult.Unreachable ->
                if (clock() - shownAt >= PIN_WAIT_MS - PIN_WAIT_SLACK_MS) PairingState.Failed("Pairing with $name timed out. Try again.")
                else PairingState.Failed("Couldn't reach $name. Is it awake?")
            is PairResult.Failed -> PairingState.Failed(failedCopy(name))
        }
    }

    private suspend fun complete(result: PairResult.Paired) {
        store.savePairing(result.pairing)
        learnHost(result.info)
        scope.launch(start = CoroutineStart.UNDISPATCHED) { guardedRefresh() }
    }

    private suspend fun guardedRefresh() {
        try {
            host.refreshApps(0)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "Could not refresh the host apps after pairing (${e::class.java.simpleName})")
        }
    }

    private suspend fun learnHost(info: ServerInfo) {
        try {
            updateHost { current ->
                current?.copy(
                    name = info.hostname.ifEmpty { current.name },
                    uniqueId = info.uniqueId,
                    mac = info.mac ?: current.mac,
                    httpsPort = info.httpsPort,
                )
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "Could not record the paired host (${e::class.java.simpleName})")
        }
    }

    private fun failedCopy(name: String) = "Pairing with $name failed."

    private suspend fun guarded(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "Pairing step failed (${e::class.java.simpleName})")
            if (mutableState.value is PairingState.ShowPin || mutableState.value is PairingState.Connecting) {
                mutableState.value = PairingState.Failed(failedCopy(host.config.value?.displayName() ?: FALLBACK_HOST_NAME))
            }
        }
    }
}
