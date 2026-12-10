package com.garulf.overwatch.steam

import android.util.Log
import com.garulf.overwatch.data.SteamDao
import com.garulf.overwatch.data.steamOwnedKey
import com.garulf.overwatch.data.toAssets
import com.garulf.overwatch.data.toEntity
import com.garulf.overwatch.data.toGame
import com.garulf.overwatch.profile.ProfileId
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface SteamStatus {
    data object Loading : SteamStatus
    data object NotSetUp : SteamStatus
    data object Ready : SteamStatus
    data object Private : SteamStatus
    data object KeyRejected : SteamStatus
    data object Unreachable : SteamStatus
}

const val STEAM_MAX_AGE_MS = 15 * 60_000L
private const val ASSET_MAX_AGE_MS = 30 * 86_400_000L
private const val EMPTY_ASSET_RETRY_MS = 86_400_000L
private const val ASSET_BATCH = 50
private const val TAG = "SteamRepository"

interface SteamLibrary {
    val status: StateFlow<SteamStatus>
    fun games(profile: ProfileId): Flow<List<SteamGame>?>
    fun assets(appId: Int): Flow<SteamAssets?>
    suspend fun assetsNow(appId: Int): SteamAssets?
    suspend fun refresh(profile: ProfileId, maxAgeMs: Long = STEAM_MAX_AGE_MS)
}

@OptIn(ExperimentalCoroutinesApi::class)
class SteamRepository(
    private val key: Flow<SteamApiKey?>,
    private val steamIds: Flow<Map<String, String>>,
    private val api: SteamWebApi,
    private val dao: SteamDao,
    private val clock: () -> Long,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
) : SteamLibrary {
    private val mutableStatus = MutableStateFlow<SteamStatus>(SteamStatus.Loading)
    override val status: StateFlow<SteamStatus> = mutableStatus

    private val locks = HashMap<String, Mutex>()
    private val assetLock = Mutex()
    private val knownIds = ConcurrentHashMap<String, String>()

    @Volatile
    private var rejected: SteamApiKey? = null

    init {
        scope.launch {
            logFailures("Could not watch the Steam settings") {
                combine(key, steamIds, ::Pair).collect { (k, ids) -> onSetup(k, ids) }
            }
        }
        scope.launch {
            logFailures("Could not watch the SteamID") {
                steamIds.collect { ids ->
                    ids.forEach { (profile, id) -> logFailures("Could not check the SteamID") { settle(profile, id) } }
                }
            }
        }
    }

    private fun onSetup(current: SteamApiKey?, ids: Map<String, String>) {
        if (current != rejected) rejected = null
        mutableStatus.update { state ->
            when {
                current == null || ids.isEmpty() -> SteamStatus.NotSetUp
                state is SteamStatus.NotSetUp || (state is SteamStatus.KeyRejected && rejected == null) -> SteamStatus.Loading
                else -> state
            }
        }
    }

    private suspend fun settle(profileId: String, steamId: String) {
        lockFor(profileId).withLock { clearIfIdChanged(profileId, steamId) }
    }

    private suspend fun clearIfIdChanged(profileId: String, steamId: String) {
        val known = knownIds[profileId] ?: dao.storedSteamId(profileId)
        if (known != null && known != steamId) dao.clearProfile(profileId)
        knownIds[profileId] = steamId
    }

    private val currentIds: Flow<Map<String, String>> = steamIds.distinctUntilChanged()

    override fun games(profile: ProfileId): Flow<List<SteamGame>?> =
        currentIds.map { it[profile.value] }.distinctUntilChanged().flatMapLatest { id ->
            if (id == null) {
                flowOf(null)
            } else {
                combine(dao.observeFetchedAt(profile.value, steamOwnedKey(id)), dao.observeGames(profile.value)) { fetchedAt, rows ->
                    if (fetchedAt == null) null else rows.map { it.toGame() }
                }
            }
        }

    override fun assets(appId: Int): Flow<SteamAssets?> = dao.observeAssets(appId).map { it?.toAssets() }

    override suspend fun assetsNow(appId: Int): SteamAssets? {
        dao.assets(appId)?.let { return it.toAssets() }
        return try {
            storeAssets(listOf(appId)).firstOrNull()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.d(TAG, redactSteam("Could not load assets: ${e.message}", key.first()))
            null
        }
    }

    override suspend fun refresh(profile: ProfileId, maxAgeMs: Long) {
        lockFor(profile.value).withLock {
            val apiKey = key.first()
            val steamId = steamIds.first()[profile.value]
            if (apiKey == null || steamId == null) {
                mutableStatus.value = SteamStatus.NotSetUp
                return
            }
            try {
                clearIfIdChanged(profile.value, steamId)
                if (apiKey == rejected) {
                    mutableStatus.value = SteamStatus.KeyRejected
                    return
                }
                if (isFresh(profile, steamId, maxAgeMs)) {
                    mutableStatus.value = SteamStatus.Ready
                    return
                }
                fetch(profile, apiKey, steamId)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                mutableStatus.value = SteamStatus.Unreachable
                Log.d(TAG, redactSteam("Steam cache failed: ${e.message}", apiKey))
            }
        }
    }

    private suspend fun fetch(profile: ProfileId, apiKey: SteamApiKey, steamId: String) {
        try {
            val owned = withContext(io) { api.ownedGames(apiKey, steamId) }
            if (!owned.visible) {
                mutableStatus.value = SteamStatus.Private
                return
            }
            val recent = withContext(io) { api.recentlyPlayed(apiKey, steamId) }
            val games = mergeRecent(owned.games, recent)
            dao.replaceGames(profile.value, steamId, games.map { it.toEntity(profile.value) }, clock())
            mutableStatus.value = SteamStatus.Ready
            scope.launch { fetchStaleAssets(games.map { it.appId }, apiKey) }
        } catch (e: SteamApiException.Unauthorized) {
            rejected = apiKey
            mutableStatus.value = SteamStatus.KeyRejected
            Log.d(TAG, redactSteam("Steam rejected the key", apiKey))
        } catch (e: IOException) {
            mutableStatus.value = SteamStatus.Unreachable
            Log.d(TAG, redactSteam("Could not reach Steam: ${e.message}", apiKey))
        }
    }

    private suspend fun fetchStaleAssets(appIds: List<Int>, apiKey: SteamApiKey) {
        assetLock.withLock {
            logFailures("Could not refresh Steam art", apiKey) {
                val now = clock()
                val stale = dao.staleAssetIds(appIds, now - ASSET_MAX_AGE_MS, now - EMPTY_ASSET_RETRY_MS)
                stale.chunked(ASSET_BATCH).forEach { storeAssets(it) }
            }
        }
    }

    private suspend fun logFailures(message: String, apiKey: SteamApiKey? = null, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.d(TAG, redactSteam("$message: ${e.message}", apiKey))
        }
    }

    private suspend fun storeAssets(appIds: List<Int>): List<SteamAssets> {
        val fetched = withContext(io) { api.assets(appIds) }
        val returned = fetched.mapTo(HashSet()) { it.appId }
        val missing = appIds.filterNot { it in returned }.map { SteamAssets(it, null, null, null, null) }
        val at = clock()
        dao.upsertAssets((fetched + missing).map { it.toEntity(at) })
        return fetched
    }

    private suspend fun isFresh(profile: ProfileId, steamId: String, maxAgeMs: Long): Boolean {
        val fetchedAt = dao.fetchedAt(profile.value, steamOwnedKey(steamId)) ?: return false
        return clock() - fetchedAt < maxAgeMs
    }

    private fun lockFor(profileId: String): Mutex = synchronized(locks) { locks.getOrPut(profileId) { Mutex() } }
}
