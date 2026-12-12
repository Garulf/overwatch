package com.garulf.overwatch.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface OwnEventDao {
    @Query("SELECT * FROM OwnEventEntity ORDER BY postedAt DESC")
    suspend fun all(): List<OwnEventEntity>

    @Upsert
    suspend fun upsert(event: OwnEventEntity)

    @Query("UPDATE OwnEventEntity SET firstSeenAt = :at WHERE firstSeenAt IS NULL")
    suspend fun markAllSeen(at: Long)

    @Query("DELETE FROM OwnEventEntity WHERE firstSeenAt IS NOT NULL AND firstSeenAt <= :cutoff")
    suspend fun deleteSeenAtOrBefore(cutoff: Long)

    @Query("DELETE FROM OwnEventEntity WHERE `key` NOT IN (SELECT `key` FROM OwnEventEntity ORDER BY postedAt DESC LIMIT :keep)")
    suspend fun keepNewest(keep: Int)
}
