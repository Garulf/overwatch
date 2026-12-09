package com.garulf.overwatch.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface PlayDefaultDao {
    @Query("SELECT option FROM PlayDefaultEntity WHERE profileId = :profileId AND itemKey = :itemKey")
    suspend fun get(profileId: String, itemKey: String): String?

    @Upsert
    suspend fun upsert(entity: PlayDefaultEntity)

    @Query("DELETE FROM PlayDefaultEntity WHERE profileId = :profileId AND itemKey = :itemKey")
    suspend fun delete(profileId: String, itemKey: String)
}
