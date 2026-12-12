package com.garulf.overwatch.steam

import android.util.Log
import com.garulf.overwatch.data.STEAM_TAGS_PREFIX
import com.garulf.overwatch.data.SteamDao
import com.garulf.overwatch.data.SteamTagEntity
import com.garulf.overwatch.data.toInfo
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
private const val TAG_LIST_MAX_AGE_MS = 30 * 86_400_000L
private const val ASSET_BATCH = 50
private const val PRESENCE_BATCH = 100
private const val TAG = "SteamRepository"

interface SteamLibrary {
    fun status(profile: ProfileId): Flow<SteamStatus>
    fun games(profile: ProfileId): Flow<List<SteamGame>?>
    fun assets(appId: Int): Flow<SteamAssets?>
    suspend fun assetsNow(appId: Int): SteamAssets?
    suspend fun refresh(profile: ProfileId, maxAgeMs: Long = STEAM_MAX_AGE_MS): SteamStatus

    fun storeInfo(appId: Int): Flow<SteamStoreInfo?> = flowOf(null)
    suspend fun storeInfos(appIds: List<Int>): Map<Int, SteamStoreInfo> = emptyMap()
    fun tagNames(): Flow<Map<Int, String>> = flowOf(emptyMap())

    /** Fetches this game's store data when it has none yet, and the tag names when they are a month old. */
    suspend fun refreshStoreInfo(appId: Int) = Unit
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
    private val results = MutableStateFlow<Map<String, SteamStatus>>(emptyMap())
    private val rejected = MutableStateFlow<SteamApiKey?>(null)

    private val locks = HashMap<String, Mutex>()
    private val assetLock = Mutex()
    private val tagLock = Mutex()
    private val knownIds = ConcurrentHashMap<String, String>()

    init {
        scope.launch {
            logFailures("Could not watch the Steam key") {
                key.collect { current -> rejected.update { if (it == current) it else null } }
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

    override fun status(profile: ProfileId): Flow<SteamStatus> =
        combine(key, steamIds, rejected, results) { current, ids, bad, stored ->
            when {
                current == null || profile.value !in ids -> SteamStatus.NotSetUp
                current == bad -> SteamStatus.KeyRejected
                else -> stored[profile.value] ?: SteamStatus.Loading
            }
        }.distinctUntilChanged()

    private fun record(profile: ProfileId, status: SteamStatus) = results.update { it + (profile.value to status) }

    private fun forget(profile: ProfileId) = results.update { it - profile.value }

    private suspend fun settle(profileId: String, steamId: String) {
        lockFor(profileId).withLock { clearIfIdChanged(profileId, steamId) }
    }

    private suspend fun clearIfIdChanged(profileId: String, steamId: String) {
        val known = knownIds[profileId] ?: dao.storedSteamId(profileId)
        if (known != null && known != steamId) {
            dao.clearProfile(profileId)
            results.update { it - profileId }
        }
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

    suspend fun presence(steamIds: List<String>): Map<String, SteamPresence>? {
        val apiKey = key.first() ?: return null
        return try {
            steamIds.distinct().chunked(PRESENCE_BATCH).flatMap { batch ->
                withContext(io) { api.summaries(apiKey, batch) }
            }.associateBy { it.steamId }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.d(TAG, redactSteam("Could not load presence: ${e.message}", apiKey))
            null
        }
    }

    override suspend fun refresh(profile: ProfileId, maxAgeMs: Long): SteamStatus {
        lockFor(profile.value).withLock { refreshLocked(profile, maxAgeMs) }
        return status(profile).first()
    }

    private suspend fun refreshLocked(profile: ProfileId, maxAgeMs: Long) {
        val apiKey = key.first()
        val steamId = steamIds.first()[profile.value]
        if (apiKey == null || steamId == null) return
        try {
            clearIfIdChanged(profile.value, steamId)
            if (apiKey == rejected.value) return
            if (isFresh(profile, steamId, maxAgeMs)) {
                record(profile, SteamStatus.Ready)
                return
            }
            fetch(profile, apiKey, steamId)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            record(profile, SteamStatus.Unreachable)
            Log.d(TAG, redactSteam("Steam cache failed: ${e.message}", apiKey))
        }
    }

    private suspend fun fetch(profile: ProfileId, apiKey: SteamApiKey, steamId: String) {
        try {
            val owned = withContext(io) { api.ownedGames(apiKey, steamId) }
            if (!owned.visible) {
                record(profile, SteamStatus.Private)
                return
            }
            val recent = withContext(io) { api.recentlyPlayed(apiKey, steamId) }
            val games = mergeRecent(owned.games, recent)
            dao.replaceGames(profile.value, steamId, games.map { it.toEntity(profile.value) }, clock())
            record(profile, SteamStatus.Ready)
            scope.launch { fetchStaleAssets(games.map { it.appId }, apiKey) }
        } catch (e: SteamApiException.Unauthorized) {
            rejected.value = apiKey
            forget(profile)
            Log.d(TAG, redactSteam("Steam rejected the key", apiKey))
        } catch (e: IOException) {
            record(profile, SteamStatus.Unreachable)
            Log.d(TAG, redactSteam("Could not reach Steam: ${e.message}", apiKey))
        }
    }

    private suspend fun fetchStaleAssets(appIds: List<Int>, apiKey: SteamApiKey) {
        assetLock.withLock {
            logFailures("Could not refresh Steam art", apiKey) {
                val now = clock()
                val withInfo = dao.storeInfosChunked(appIds).mapTo(HashSet()) { it.appId }
                val stale = dao.staleAssetIds(appIds, now - ASSET_MAX_AGE_MS, now - EMPTY_ASSET_RETRY_MS) +
                    appIds.filterNot { it in withInfo }
                stale.distinct().chunked(ASSET_BATCH).forEach { storeAssets(it) }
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
        val fetched = withContext(io) { api.storeItems(appIds) }
        val returned = fetched.mapTo(HashSet()) { it.assets.appId }
        val missing = appIds.filterNot { it in returned }
        val at = clock()
        dao.upsertAssets((fetched.map { it.assets } + missing.map { SteamAssets(it, null, null, null, null) }).map { it.toEntity(at) })
        dao.upsertStoreInfo((fetched.map { it.info } + missing.map { SteamStoreInfo(it) }).map { it.toEntity(at) })
        return fetched.map { it.assets }
    }

    override fun storeInfo(appId: Int): Flow<SteamStoreInfo?> = dao.observeStoreInfo(appId).map { it?.toInfo() }

    override suspend fun storeInfos(appIds: List<Int>): Map<Int, SteamStoreInfo> =
        dao.storeInfosChunked(appIds).associate { it.appId to it.toInfo() }

    override fun tagNames(): Flow<Map<Int, String>> = dao.observeTags().map { tags -> tags.associate { it.tagId to it.name } }

    override suspend fun refreshStoreInfo(appId: Int) {
        logFailures("Could not load store data", key.first()) {
            if (dao.storeInfos(listOf(appId)).isEmpty()) assetLock.withLock { storeAssets(listOf(appId)) }
            refreshTagNames()
        }
    }

    private suspend fun refreshTagNames() = tagLock.withLock {
        val sync = dao.tagSync()
        if (sync != null && clock() - sync.fetchedAt < TAG_LIST_MAX_AGE_MS) return@withLock
        val hash = sync?.listKey?.removePrefix(STEAM_TAGS_PREFIX)?.takeIf { it.isNotEmpty() }
        val list = withContext(io) { api.tagList(hash) }
        dao.saveTags(list.names.map { (id, name) -> SteamTagEntity(id, name) }, list.versionHash, clock())
    }

    private suspend fun isFresh(profile: ProfileId, steamId: String, maxAgeMs: Long): Boolean {
        val fetchedAt = dao.fetchedAt(profile.value, steamOwnedKey(steamId)) ?: return false
        return clock() - fetchedAt < maxAgeMs
    }

    private fun lockFor(profileId: String): Mutex = synchronized(locks) { locks.getOrPut(profileId) { Mutex() } }
}

internal suspend fun refreshSteamProfiles(library: SteamLibrary, profiles: List<ProfileId>): Boolean {
    for (profile in profiles) {
        if (library.refresh(profile, 0) == SteamStatus.Unreachable) return true
    }
    return false
}
