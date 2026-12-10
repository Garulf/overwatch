package com.garulf.overwatch.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface PlayDefaultDao {
    @Query("SELECT option FROM PlayDefaultEntity WHERE profileId = :profileId AND itemKey = :itemKey")
    fun observe(profileId: String, itemKey: String): Flow<String?>

    @Query("SELECT * FROM PlayDefaultEntity")
    suspend fun all(): List<PlayDefaultEntity>

    @Upsert
    suspend fun upsert(entity: PlayDefaultEntity)

    @Query("DELETE FROM PlayDefaultEntity WHERE profileId = :profileId")
    suspend fun deleteProfile(profileId: String)

    @Query("DELETE FROM PlayDefaultEntity WHERE profileId = :profileId AND itemKey LIKE 'plex:%'")
    suspend fun clearPlex(profileId: String)

    @Query("DELETE FROM PlayDefaultEntity WHERE itemKey LIKE 'plex:%'")
    suspend fun clearPlexAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<PlayDefaultEntity>)

    @Transaction
    suspend fun replaceProfile(profileId: String, entities: List<PlayDefaultEntity>) {
        deleteProfile(profileId)
        insertAll(entities)
    }
}
