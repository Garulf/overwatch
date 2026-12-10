package com.garulf.overwatch.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

const val HOST_APPS_KEY = "host:apps"

@Dao
interface HostAppDao {
    @Query("SELECT * FROM HostAppEntity WHERE hostId = :hostId ORDER BY position")
    fun observe(hostId: String): Flow<List<HostAppEntity>>

    @Query("SELECT fetchedAt FROM GameSync WHERE scope = :scope AND listKey = :listKey")
    suspend fun fetchedAt(scope: String, listKey: String): Long?

    @Query("DELETE FROM HostAppEntity WHERE hostId = :hostId")
    suspend fun deleteApps(hostId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertApps(apps: List<HostAppEntity>)

    @Upsert
    suspend fun upsertSync(sync: GameSync)

    @Query("DELETE FROM GameSync WHERE scope = :hostId AND listKey = '$HOST_APPS_KEY'")
    suspend fun deleteSync(hostId: String)

    @Transaction
    suspend fun replace(hostId: String, apps: List<HostAppEntity>, fetchedAt: Long) {
        deleteApps(hostId)
        insertApps(apps)
        upsertSync(GameSync(hostId, HOST_APPS_KEY, fetchedAt))
    }

    @Transaction
    suspend fun clear(hostId: String) {
        deleteApps(hostId)
        deleteSync(hostId)
    }
}
