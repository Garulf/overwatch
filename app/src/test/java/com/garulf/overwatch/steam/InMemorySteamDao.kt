package com.garulf.overwatch.steam

import com.garulf.overwatch.data.GameSync
import com.garulf.overwatch.data.SteamAssetsEntity
import com.garulf.overwatch.data.SteamDao
import com.garulf.overwatch.data.SteamGameEntity
import com.garulf.overwatch.data.STEAM_OWNED_PREFIX
import com.garulf.overwatch.data.STEAM_TAGS_PREFIX
import com.garulf.overwatch.data.STEAM_TAGS_SCOPE
import com.garulf.overwatch.data.SteamStoreInfoEntity
import com.garulf.overwatch.data.SteamTagEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

class InMemorySteamDao : SteamDao {
    private data class State(
        val games: Map<Pair<String, Int>, SteamGameEntity> = emptyMap(),
        val assets: Map<Int, SteamAssetsEntity> = emptyMap(),
        val infos: Map<Int, SteamStoreInfoEntity> = emptyMap(),
        val tags: Map<Int, SteamTagEntity> = emptyMap(),
        val sync: Map<Pair<String, String>, Long> = emptyMap(),
    )

    private val state = MutableStateFlow(State())
    var clearCount = 0
        private set
    var failure: RuntimeException? = null
    var assetFailure: RuntimeException? = null
    var storedIdFailure: RuntimeException? = null

    fun seedGames(profileId: String, steamId: String, games: List<SteamGameEntity>, fetchedAt: Long) {
        state.update { s ->
            s.copy(
                games = s.games.filterKeys { it.first != profileId } + games.associateBy { it.profileId to it.appId },
                sync = s.sync.filterKeys { it.first != profileId } + ((profileId to STEAM_OWNED_PREFIX + steamId) to fetchedAt),
            )
        }
    }

    fun seedAssets(entity: SteamAssetsEntity) = state.update { it.copy(assets = it.assets + (entity.appId to entity)) }

    fun seedStoreInfo(entity: SteamStoreInfoEntity) = state.update { it.copy(infos = it.infos + (entity.appId to entity)) }

    fun seedTags(tags: List<SteamTagEntity>, hash: String, fetchedAt: Long) = state.update {
        it.copy(tags = tags.associateBy { tag -> tag.tagId }, sync = it.sync + ((STEAM_TAGS_SCOPE to STEAM_TAGS_PREFIX + hash) to fetchedAt))
    }

    override fun observeStoreInfo(appId: Int): Flow<SteamStoreInfoEntity?> = state.map { it.infos[appId] }

    override suspend fun storeInfos(appIds: List<Int>): List<SteamStoreInfoEntity> = appIds.mapNotNull { state.value.infos[it] }

    override suspend fun upsertStoreInfo(list: List<SteamStoreInfoEntity>) {
        state.update { it.copy(infos = it.infos + list.associateBy { info -> info.appId }) }
    }

    override fun observeTags(): Flow<List<SteamTagEntity>> = state.map { it.tags.values.toList() }

    override suspend fun tagSync(): GameSync? =
        state.value.sync.entries.firstOrNull { it.key.first == STEAM_TAGS_SCOPE }?.let { GameSync(it.key.first, it.key.second, it.value) }

    override suspend fun deleteTags() = state.update { it.copy(tags = emptyMap()) }

    override suspend fun insertTags(tags: List<SteamTagEntity>) = state.update { it.copy(tags = it.tags + tags.associateBy { tag -> tag.tagId }) }

    override suspend fun deleteTagSync() = state.update { s -> s.copy(sync = s.sync.filterKeys { it.first != STEAM_TAGS_SCOPE }) }

    fun gamesOf(profileId: String) = state.value.games.values.filter { it.profileId == profileId }

    override fun observeGames(profileId: String): Flow<List<SteamGameEntity>> =
        state.map { s -> s.games.values.filter { it.profileId == profileId }.sortedBy { it.name.lowercase() } }

    override fun observeFetchedAt(scope: String, listKey: String): Flow<Long?> = state.map { it.sync[scope to listKey] }

    override suspend fun fetchedAt(scope: String, listKey: String): Long? = state.value.sync[scope to listKey]

    override suspend fun storedSteamId(profileId: String): String? {
        storedIdFailure?.let { throw it }
        return storedId(profileId)
    }

    private fun storedId(profileId: String): String? =
        state.value.sync.keys.firstOrNull { it.first == profileId && it.second.startsWith(STEAM_OWNED_PREFIX) }
            ?.second?.removePrefix(STEAM_OWNED_PREFIX)

    override suspend fun gameName(profileId: String, appId: Int): String? = state.value.games[profileId to appId]?.name

    override fun observeAssets(appId: Int): Flow<SteamAssetsEntity?> = state.map { it.assets[appId] }

    override suspend fun assets(appId: Int): SteamAssetsEntity? = state.value.assets[appId]

    override suspend fun freshAssetIds(appIds: List<Int>, since: Long, emptySince: Long): List<Int> {
        assetFailure?.let { throw it }
        return appIds.filter {
            val row = state.value.assets[it] ?: return@filter false
            val empty = row.capsule == null && row.header == null && row.hero == null && row.logo == null
            row.fetchedAt >= if (empty) emptySince else since
        }
    }

    override suspend fun upsertAssets(list: List<SteamAssetsEntity>) {
        state.update { it.copy(assets = it.assets + list.associateBy { a -> a.appId }) }
    }

    override suspend fun deleteGames(profileId: String) {
        state.update { s -> s.copy(games = s.games.filterKeys { it.first != profileId }) }
    }

    override suspend fun insertGames(games: List<SteamGameEntity>) {
        failure?.let { throw it }
        state.update { it.copy(games = it.games + games.associateBy { g -> g.profileId to g.appId }) }
    }

    override suspend fun deleteOwnedSync(profileId: String) {
        state.update { s ->
            s.copy(sync = s.sync.filterKeys { !(it.first == profileId && it.second.startsWith(STEAM_OWNED_PREFIX)) })
        }
    }

    override suspend fun upsertSync(sync: GameSync) {
        state.update { it.copy(sync = it.sync + ((sync.scope to sync.listKey) to sync.fetchedAt)) }
    }

    override suspend fun clearProfile(profileId: String) {
        clearCount++
        super.clearProfile(profileId)
    }
}
