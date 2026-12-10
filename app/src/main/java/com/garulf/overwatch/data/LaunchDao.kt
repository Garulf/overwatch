package com.garulf.overwatch.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface LaunchDao {
    @Transaction
    suspend fun recordLaunch(profileId: String, itemKey: String, at: Long) {
        if (increment(profileId, itemKey, at) == 0) insert(profileId, itemKey, at)
    }

    @Query(
        "UPDATE LaunchStat SET lastLaunchedAt = :at, launchCount = launchCount + 1 " +
            "WHERE profileId = :profileId AND itemKey = :itemKey",
    )
    suspend fun increment(profileId: String, itemKey: String, at: Long): Int

    @Query("INSERT INTO LaunchStat (profileId, itemKey, lastLaunchedAt, launchCount) VALUES (:profileId, :itemKey, :at, 1)")
    suspend fun insert(profileId: String, itemKey: String, at: Long)

    @Query("DELETE FROM LaunchStat WHERE itemKey LIKE 'plex:%'")
    suspend fun clearPlexStatsAll()

    @Query("DELETE FROM LaunchStat WHERE profileId = :profileId")
    suspend fun deleteProfile(profileId: String)

    @Query("SELECT * FROM LaunchStat WHERE profileId = :profileId ORDER BY lastLaunchedAt DESC LIMIT 1")
    suspend fun latest(profileId: String): LaunchStat?

    @Query("SELECT * FROM LaunchStat WHERE profileId = :profileId")
    fun observe(profileId: String): Flow<List<LaunchStat>>
}
