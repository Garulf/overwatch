package com.garulf.overwatch.gamestream

import android.util.Log
import com.garulf.overwatch.data.HOST_APPS_KEY
import com.garulf.overwatch.data.HostAppDao
import com.garulf.overwatch.data.HostAppEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLPeerUnverifiedException

const val HOST_APPS_MAX_AGE_MS = 10 * 60_000L

private const val TAG = "GameHostRepository"
private const val STATUS_UNAUTHORIZED = 401
private const val WAKE_TIMEOUT_MS = 120_000L
private const val WAKE_POLL_MS = 3_000L
private const val WAKE_RESEND_MS = 15_000L
private val SAFE_NAME = Regex("^[0-9A-Za-z_-]{1,64}$")

internal enum class PairedWake { AWAKE, WAKING, SENT, NEEDS_PAIRING, NO_MAC, FAILED }

sealed interface HostState {
    data object NotSetUp : HostState
    data object Checking : HostState
    data object Asleep : HostState
    data object Waking : HostState
    data class Awake(val info: ServerInfo, val paired: Boolean) : HostState
}

interface GameHost {
    val config: StateFlow<GameHostConfig?>
    val state: StateFlow<HostState>
    val apps: Flow<List<HostApp>?>
    val canWake: StateFlow<Boolean>

    suspend fun check(): HostState

    suspend fun refreshApps(maxAgeMs: Long = HOST_APPS_MAX_AGE_MS)

    suspend fun wakeAndWait(timeoutMs: Long = WAKE_TIMEOUT_MS, pollMs: Long = WAKE_POLL_MS): Boolean

    suspend fun wakeOnly(): Boolean

    fun startPolling(owner: Any)

    fun stopPolling(owner: Any)

    suspend fun forgetApps()

    suspend fun appArt(hostId: String, appId: String): ByteArray?

    /** Ends the app running on the paired host, then rechecks it. False when there is no pairing or the host refused. */
    suspend fun stopGame(): Boolean
}

class GameHostRepository(
    config: Flow<GameHostConfig?>,
    private val pairing: Flow<Pairing?>,
    private val api: GameStreamApi,
    private val dao: HostAppDao,
    private val artDir: File,
    private val wol: WakeOnLan,
    private val updateHost: suspend ((GameHostConfig?) -> GameHostConfig?) -> Unit,
    private val clock: () -> Long,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val pollMs: Long = 10_000,
    private val openPlayerCount: StateFlow<Int> = MutableStateFlow(0),
    private val onPollChange: (previous: HostState, current: HostState) -> Unit = { _, _ -> },
) : GameHost {
    override val config: StateFlow<GameHostConfig?> = config.stateIn(scope, SharingStarted.Eagerly, null)

    private val source = config
    private val mutableState = MutableStateFlow<HostState>(HostState.NotSetUp)
    override val state: StateFlow<HostState> = mutableState

    override val canWake: StateFlow<Boolean> = config
        .map { it != null && it.address.isNotBlank() && it.mac?.let(::isValidMac) == true }
        .stateIn(scope, SharingStarted.Eagerly, false)

    override val apps: Flow<List<HostApp>?> = pairing.flatMapLatest { p ->
        if (p == null) flowOf(null)
        else dao.observe(p.hostUniqueId).map { rows -> rows.takeIf { it.isNotEmpty() }?.map { HostApp(it.appId, it.title, it.hdr) } }
    }

    private val refreshLock = Mutex()
    private val artLock = Mutex()
    @Volatile private var artGeneration = 0
    private val pollers = mutableSetOf<Any>()
    private var pollJob: Job? = null
    private var wakeWatch: Job? = null

    init {
        scope.launch {
            logFailures("Could not watch the host settings") {
                var last: String? = null
                source.map { it?.address }.distinctUntilChanged().collect { address ->
                    when {
                        address == null -> mutableState.value = HostState.NotSetUp
                        mutableState.value is HostState.NotSetUp || (last != null && last != address) ->
                            mutableState.value = HostState.Checking
                    }
                    last = address
                }
            }
        }
    }

    override suspend fun check(): HostState {
        val host = source.first()
        if (host == null) {
            mutableState.value = HostState.NotSetUp
            return HostState.NotSetUp
        }
        if (mutableState.value is HostState.NotSetUp) mutableState.value = HostState.Checking
        val result = probe(host)
        if (source.first()?.address != host.address) return mutableState.value
        publish(result)
        return result
    }

    private suspend fun probe(host: GameHostConfig): HostState {
        val paired = pairing.first()
        return try {
            val (info, secure) = readServerInfo(host, paired)
            learn(host, info, httpOnly = !secure && paired != null)
            HostState.Awake(info, paired = secure && paired?.hostUniqueId == info.uniqueId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is IOException) Log.d(TAG, "Host check failed: ${e.message}")
            HostState.Asleep
        }
    }

    private suspend fun readServerInfo(host: GameHostConfig, paired: Pairing?): Pair<ServerInfo, Boolean> {
        if (paired == null) return api.serverInfo(host, null) to false
        return try {
            api.serverInfo(host, paired) to true
        } catch (e: SSLException) {
            if (!e.rejectsPinnedCertificate()) throw e
            api.serverInfo(host, null) to false
        } catch (e: GameStreamStatusException) {
            if (e.code != STATUS_UNAUTHORIZED) throw e
            api.serverInfo(host, null) to false
        }
    }

    private fun SSLException.rejectsPinnedCertificate() =
        this is SSLPeerUnverifiedException || generateSequence<Throwable>(this) { it.cause }.any { it is CertificateException }

    private suspend fun learn(host: GameHostConfig, info: ServerInfo, httpOnly: Boolean) {
        val learned = host.copy(
            name = info.hostname.ifBlank { null } ?: host.name,
            uniqueId = if (httpOnly) host.uniqueId else info.uniqueId.ifBlank { null } ?: host.uniqueId,
            httpsPort = if (httpOnly) host.httpsPort else info.httpsPort,
            mac = info.mac ?: host.mac,
        )
        if (learned == host) return
        logFailures("Could not save the host details") {
            updateHost { current ->
                if (current?.address != host.address) current
                else current.copy(name = learned.name, uniqueId = learned.uniqueId, httpsPort = learned.httpsPort, mac = learned.mac)
            }
        }
    }

    private fun publish(result: HostState) {
        val previous = mutableState.getAndUpdate { if (result is HostState.Asleep && it is HostState.Waking) it else result }
        val becamePaired = result is HostState.Awake && result.paired && !(previous is HostState.Awake && previous.paired)
        if (!becamePaired) return
        val maxAgeMs = if (previous == HostState.Checking) HOST_APPS_MAX_AGE_MS else 0
        scope.launch { refreshApps(maxAgeMs) }
    }

    override suspend fun refreshApps(maxAgeMs: Long) {
        logFailures("Could not refresh the host apps") {
            refreshList(maxAgeMs)?.let { syncArt(it) }
        }
    }

    private class ListedApps(
        val host: GameHostConfig,
        val pairing: Pairing,
        val apps: List<HostApp>,
        val unchanged: Set<String>,
        val generation: Int,
    )

    private suspend fun refreshList(maxAgeMs: Long): ListedApps? {
        val host = source.first() ?: return null
        return refreshLock.withLock {
            val paired = pairing.first() ?: return@withLock null
            val fetched = dao.fetchedAt(paired.hostUniqueId, HOST_APPS_KEY)
            if (fetched != null && clock() - fetched < maxAgeMs) return@withLock null
            val listed = api.appList(host, paired)
            val previous = dao.observe(paired.hostUniqueId).first().associate { it.appId to it.title }
            val rows = listed.mapIndexed { index, app ->
                HostAppEntity(paired.hostUniqueId, app.appId, app.title, app.hdr, index)
            }
            dao.replace(paired.hostUniqueId, rows, clock())
            val unchanged = listed.filter { previous[it.appId] == it.title }.mapTo(HashSet()) { it.appId }
            ListedApps(host, paired, listed, unchanged, ++artGeneration)
        }
    }

    private suspend fun syncArt(listed: ListedApps) = artLock.withLock {
        if (listed.generation != artGeneration) return@withLock
        val dir = artFolder(listed.pairing.hostUniqueId) ?: return@withLock
        val wanted = listed.apps.mapNotNull { app -> app.appId.takeIf(SAFE_NAME::matches) }.toSet()
        val present = withContext(io) {
            dir.listFiles()?.filter { it.name.removeSuffix(".png") !in wanted }?.forEach { it.delete() }
            dir.list()?.toSet().orEmpty()
        }
        val missing = wanted.filterNot { it in listed.unchanged && "$it.png" in present }
        downloadArt(listed, dir, missing)
    }

    private suspend fun downloadArt(listed: ListedApps, dir: File, missing: List<String>) {
        for ((index, appId) in missing.withIndex()) {
            if (listed.generation != artGeneration) return
            if (openPlayerCount.value > 0) {
                // Leave the lock free for forgetting this PC or refreshing its list while playing.
                scope.launch {
                    openPlayerCount.first { it == 0 }
                    logFailures("Could not resume downloading host art") {
                        artLock.withLock {
                            if (pairing.first() == listed.pairing && source.first()?.address == listed.host.address) {
                                downloadArt(listed, dir, missing.drop(index))
                            }
                        }
                    }
                }
                return
            }
            try {
                storeArt(dir, "$appId.png", api.appAsset(listed.host, listed.pairing, appId))
            } catch (e: IOException) {
                Log.d(TAG, "Could not download art for $appId: ${e.message}")
            }
        }
    }

    private suspend fun storeArt(dir: File, name: String, bytes: ByteArray) {
        if (bytes.isEmpty()) return
        withContext(io) {
            dir.mkdirs()
            val partial = File(dir, "$name.tmp")
            try {
                partial.writeBytes(bytes)
                if (!partial.renameTo(File(dir, name))) partial.delete()
            } catch (e: IOException) {
                partial.delete()
                throw e
            }
        }
    }

    private fun artFolder(hostId: String): File? = if (SAFE_NAME.matches(hostId)) File(artDir, hostId) else null

    override suspend fun appArt(hostId: String, appId: String): ByteArray? {
        if (!SAFE_NAME.matches(appId) || pairing.first()?.hostUniqueId != hostId) return null
        val folder = artFolder(hostId) ?: return null
        return withContext(io) {
            try {
                File(folder, "$appId.png").takeIf { it.isFile }?.readBytes()
            } catch (_: IOException) {
                null
            }
        }
    }

    override suspend fun stopGame(): Boolean {
        val host = source.first() ?: return false
        val paired = pairing.first() ?: return false
        val stopped = api.cancel(host, paired)
        check()
        return stopped
    }

    override suspend fun forgetApps() {
        val ids = setOfNotNull(pairing.first()?.hostUniqueId, source.first()?.uniqueId)
        logFailures("Could not forget the host apps") {
            refreshLock.withLock {
                artLock.withLock {
                    artGeneration++
                    ids.forEach { id ->
                        dao.clear(id)
                        artFolder(id)?.let { folder -> withContext(io) { folder.deleteRecursively() } }
                    }
                }
            }
        }
    }

    internal suspend fun pairedPc(): GameHostConfig? {
        val id = pairing.first()?.hostUniqueId?.takeIf { it.isNotBlank() } ?: return null
        return source.first()?.takeIf { it.uniqueId == id && it.address.isNotBlank() }
    }

    internal suspend fun wakePaired(expected: GameHostConfig): PairedWake {
        if (pairedPc() != expected) return PairedWake.NEEDS_PAIRING
        if (state.value == HostState.Waking) return PairedWake.WAKING
        val status = check()
        if (status is HostState.Awake) {
            return if (status.paired && status.info.uniqueId == expected.uniqueId) PairedWake.AWAKE
            else PairedWake.NEEDS_PAIRING
        }
        if (status != HostState.Asleep || pairedPc() != expected) return PairedWake.NEEDS_PAIRING
        if (expected.mac?.let(::isValidMac) != true) return PairedWake.NO_MAC
        currentCoroutineContext().ensureActive()
        return if (wakeOnly(expected)) PairedWake.SENT else PairedWake.FAILED
    }

    override suspend fun wakeOnly(): Boolean {
        return wakeOnly(source.first() ?: return false)
    }

    private suspend fun wakeOnly(host: GameHostConfig): Boolean {
        if (!sendWake(host)) return false
        mutableState.value = HostState.Waking
        synchronized(pollers) {
            wakeWatch?.cancel()
            wakeWatch = scope.launch {
                val awake = watchUntilAwake(host, WAKE_TIMEOUT_MS, WAKE_POLL_MS)
                if (awake != null) publish(awake) else mutableState.update { if (it == HostState.Waking) HostState.Asleep else it }
            }
        }
        return true
    }

    override suspend fun wakeAndWait(timeoutMs: Long, pollMs: Long): Boolean {
        val host = source.first() ?: return false
        val before = mutableState.value
        if (!sendWake(host)) return false
        mutableState.value = HostState.Waking
        val awake = try {
            watchUntilAwake(host, timeoutMs, pollMs)
        } catch (e: CancellationException) {
            mutableState.update { if (it == HostState.Waking) stateWithoutThisWake(before) else it }
            throw e
        }
        if (awake == null) {
            mutableState.value = HostState.Asleep
            return false
        }
        mutableState.value = awake
        if (awake.paired) refreshListNowArtLater()
        return true
    }

    private fun stateWithoutThisWake(before: HostState): HostState {
        val stillWatched = synchronized(pollers) { wakeWatch?.isActive == true }
        return if (before == HostState.Waking && !stillWatched) HostState.Asleep else before
    }

    private suspend fun refreshListNowArtLater() {
        logFailures("Could not refresh the host apps after waking") {
            val listed = refreshList(0) ?: return@logFailures
            scope.launch { logFailures("Could not refresh the host art") { syncArt(listed) } }
        }
    }

    private suspend fun watchUntilAwake(host: GameHostConfig, timeoutMs: Long, pollMs: Long): HostState.Awake? =
        withTimeoutOrNull(timeoutMs) {
            val resending = scope.launch { keepSendingWake(host) }
            try {
                pollUntilAwake(host, pollMs)
            } finally {
                resending.cancel()
            }
        }

    private suspend fun pollUntilAwake(host: GameHostConfig, pollMs: Long): HostState.Awake {
        while (true) {
            val result = probe(host)
            if (result is HostState.Awake) return result
            delay(pollMs)
        }
    }

    /** A PC that is still going to sleep, or a Wi-Fi drop, can miss a whole burst. */
    private suspend fun keepSendingWake(host: GameHostConfig) {
        while (true) {
            delay(WAKE_RESEND_MS)
            logFailures("Could not send the wake packets again") { sendWake(host) }
        }
    }

    private suspend fun sendWake(host: GameHostConfig?): Boolean {
        val mac = host?.mac ?: return false
        return try {
            wol.send(mac, host.address)
            true
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    override fun startPolling(owner: Any) {
        synchronized(pollers) {
            pollers += owner
            if (pollJob == null) pollJob = scope.launch { pollLoop() }
        }
    }

    override fun stopPolling(owner: Any) {
        synchronized(pollers) {
            pollers -= owner
            if (pollers.isEmpty()) {
                pollJob?.cancel()
                pollJob = null
                mutableState.update { if (it is HostState.Awake || it == HostState.Asleep) HostState.Checking else it }
            }
        }
    }

    private suspend fun pollLoop() {
        var baseline: HostState? = null
        while (true) {
            logFailures("Host poll failed") {
                val result = check()
                baseline?.takeIf { it != result }?.let { onPollChange(it, result) }
                baseline = result
            }
            delay(pollMs)
        }
    }

    private suspend fun logFailures(message: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.d(TAG, "$message: ${e.message}")
        }
    }
}
