package com.garulf.overwatch.steam

import com.garulf.overwatch.data.GameSync
import com.garulf.overwatch.data.SteamAssetsEntity
import com.garulf.overwatch.data.SteamDao
import com.garulf.overwatch.data.SteamGameEntity
import com.garulf.overwatch.data.STEAM_OWNED_PREFIX
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

class InMemorySteamDao : SteamDao {
    private data class State(
        val games: Map<Pair<String, Int>, SteamGameEntity> = emptyMap(),
        val assets: Map<Int, SteamAssetsEntity> = emptyMap(),
        val sync: Map<Pair<String, String>, Long> = emptyMap(),
    )

    private val state = MutableStateFlow(State())
    var clearCount = 0
        private set

    fun seedGames(profileId: String, steamId: String, games: List<SteamGameEntity>, fetchedAt: Long) {
        state.update { s ->
            s.copy(
                games = s.games.filterKeys { it.first != profileId } + games.associateBy { it.profileId to it.appId },
                sync = s.sync.filterKeys { it.first != profileId } + ((profileId to STEAM_OWNED_PREFIX + steamId) to fetchedAt),
            )
        }
    }

    fun seedAssets(entity: SteamAssetsEntity) = state.update { it.copy(assets = it.assets + (entity.appId to entity)) }

    fun gamesOf(profileId: String) = state.value.games.values.filter { it.profileId == profileId }

    override fun observeGames(profileId: String): Flow<List<SteamGameEntity>> =
        state.map { s -> s.games.values.filter { it.profileId == profileId }.sortedBy { it.name.lowercase() } }

    override fun observeFetchedAt(scope: String, listKey: String): Flow<Long?> = state.map { it.sync[scope to listKey] }

    override suspend fun fetchedAt(scope: String, listKey: String): Long? = state.value.sync[scope to listKey]

    override suspend fun storedSteamId(profileId: String): String? =
        state.value.sync.keys.firstOrNull { it.first == profileId && it.second.startsWith(STEAM_OWNED_PREFIX) }
            ?.second?.removePrefix(STEAM_OWNED_PREFIX)

    override fun observeAssets(appId: Int): Flow<SteamAssetsEntity?> = state.map { it.assets[appId] }

    override suspend fun assets(appId: Int): SteamAssetsEntity? = state.value.assets[appId]

    override suspend fun freshAssetIds(appIds: List<Int>, since: Long): List<Int> =
        appIds.filter { (state.value.assets[it]?.fetchedAt ?: Long.MIN_VALUE) >= since }

    override suspend fun upsertAssets(list: List<SteamAssetsEntity>) {
        state.update { it.copy(assets = it.assets + list.associateBy { a -> a.appId }) }
    }

    override suspend fun deleteGames(profileId: String) {
        state.update { s -> s.copy(games = s.games.filterKeys { it.first != profileId }) }
    }

    override suspend fun insertGames(games: List<SteamGameEntity>) {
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
