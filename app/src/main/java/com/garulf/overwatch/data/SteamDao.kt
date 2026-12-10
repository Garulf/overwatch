package com.garulf.overwatch.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

const val STEAM_OWNED_PREFIX = "steam:owned:"
private const val ID_LOOKUP_CHUNK = 500

fun steamOwnedKey(steamId: String) = STEAM_OWNED_PREFIX + steamId

@Dao
interface SteamDao {
    @Query("SELECT * FROM SteamGameEntity WHERE profileId = :profileId ORDER BY name COLLATE NOCASE, appId")
    fun observeGames(profileId: String): Flow<List<SteamGameEntity>>

    @Query("SELECT fetchedAt FROM GameSync WHERE scope = :scope AND listKey = :listKey")
    fun observeFetchedAt(scope: String, listKey: String): Flow<Long?>

    @Query("SELECT fetchedAt FROM GameSync WHERE scope = :scope AND listKey = :listKey")
    suspend fun fetchedAt(scope: String, listKey: String): Long?

    @Query(
        "SELECT substr(listKey, ${STEAM_OWNED_PREFIX.length + 1}) FROM GameSync " +
            "WHERE scope = :profileId AND listKey LIKE 'steam:owned:%' LIMIT 1",
    )
    suspend fun storedSteamId(profileId: String): String?

    @Query("SELECT name FROM SteamGameEntity WHERE profileId = :profileId AND appId = :appId")
    suspend fun gameName(profileId: String, appId: Int): String?

    @Query("SELECT * FROM SteamAssetsEntity WHERE appId = :appId")
    fun observeAssets(appId: Int): Flow<SteamAssetsEntity?>

    @Query("SELECT * FROM SteamAssetsEntity WHERE appId = :appId")
    suspend fun assets(appId: Int): SteamAssetsEntity?

    @Query(
        "SELECT appId FROM SteamAssetsEntity WHERE appId IN (:appIds) AND " +
            "fetchedAt >= CASE WHEN capsule IS NULL AND header IS NULL AND hero IS NULL AND logo IS NULL " +
            "THEN :emptySince ELSE :since END",
    )
    suspend fun freshAssetIds(appIds: List<Int>, since: Long, emptySince: Long): List<Int>

    @Upsert
    suspend fun upsertAssets(list: List<SteamAssetsEntity>)

    @Query("DELETE FROM SteamGameEntity WHERE profileId = :profileId")
    suspend fun deleteGames(profileId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGames(games: List<SteamGameEntity>)

    @Query("DELETE FROM GameSync WHERE scope = :profileId AND listKey LIKE 'steam:owned:%'")
    suspend fun deleteOwnedSync(profileId: String)

    @Upsert
    suspend fun upsertSync(sync: GameSync)

    @Transaction
    suspend fun replaceGames(profileId: String, steamId: String, games: List<SteamGameEntity>, fetchedAt: Long) {
        deleteGames(profileId)
        insertGames(games)
        deleteOwnedSync(profileId)
        upsertSync(GameSync(profileId, steamOwnedKey(steamId), fetchedAt))
    }

    @Transaction
    suspend fun clearProfile(profileId: String) {
        deleteGames(profileId)
        deleteOwnedSync(profileId)
    }

    suspend fun staleAssetIds(appIds: List<Int>, olderThan: Long, emptyOlderThan: Long = olderThan): List<Int> {
        val fresh = appIds.chunked(ID_LOOKUP_CHUNK).flatMapTo(HashSet()) { freshAssetIds(it, olderThan, emptyOlderThan) }
        return appIds.filterNot { it in fresh }
    }
}
