package com.garulf.overwatch.data

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import kotlinx.coroutines.flow.Flow

data class PlexRow(
    @Embedded val item: PlexItemEntity,
    val viewOffsetMs: Long?,
    val viewCount: Int?,
    val lastViewedAt: Long?,
    val viewedLeafCount: Int?,
)

data class PlexTitleRow(val title: String, val grandparentTitle: String?, val kind: PlexKind)

private const val ROW_COLUMNS =
    "i.*, w.viewOffsetMs AS viewOffsetMs, w.viewCount AS viewCount, " +
        "w.lastViewedAt AS lastViewedAt, w.viewedLeafCount AS viewedLeafCount"

@Dao
interface PlexDao {
    @Query(
        "SELECT $ROW_COLUMNS FROM PlexListEntry e JOIN PlexItemEntity i ON i.ratingKey = e.ratingKey " +
            "LEFT JOIN PlexWatchEntity w ON w.profileId = e.profileId AND w.ratingKey = e.ratingKey " +
            "WHERE e.profileId = :profileId AND e.listKey = :listKey ORDER BY e.position",
    )
    fun observeRows(profileId: String, listKey: String): Flow<List<PlexRow>>

    @Query("SELECT MAX(fetchedAt) FROM PlexSync WHERE profileId = :profileId")
    fun observeLastRefresh(profileId: String): Flow<Long?>

    @Query("SELECT fetchedAt FROM PlexSync WHERE profileId = :profileId AND listKey = :listKey")
    fun observeFetchedAt(profileId: String, listKey: String): Flow<Long?>

    @Query(
        "SELECT $ROW_COLUMNS FROM PlexItemEntity i " +
            "LEFT JOIN PlexWatchEntity w ON w.profileId = :profileId AND w.ratingKey = i.ratingKey " +
            "WHERE i.ratingKey = :ratingKey",
    )
    fun observeRow(profileId: String, ratingKey: String): Flow<PlexRow?>

    @Query("SELECT title, grandparentTitle, kind FROM PlexItemEntity WHERE ratingKey = :ratingKey")
    suspend fun titleOf(ratingKey: String): PlexTitleRow?

    @Query("SELECT fetchedAt FROM PlexSync WHERE profileId = :profileId AND listKey = :listKey")
    suspend fun fetchedAt(profileId: String, listKey: String): Long?

    @Transaction
    suspend fun replaceList(profileId: String, listKey: String, items: List<PlexItem>, fetchedAt: Long) {
        upsertItems(items.map { it.toEntity() })
        upsertWatches(items.map { it.toWatch(profileId) })
        deleteEntries(profileId, listKey)
        insertEntries(items.mapIndexed { index, item -> PlexListEntry(profileId, listKey, index, item.ratingKey) })
        upsertSync(PlexSync(profileId, listKey, fetchedAt))
    }

    @Transaction
    suspend fun upsertItem(profileId: String, item: PlexItem) {
        upsertItems(listOf(item.toEntity()))
        upsertWatches(listOf(item.toWatch(profileId)))
    }

    @Query("DELETE FROM PlexListEntry WHERE profileId = :profileId AND ratingKey = :ratingKey")
    suspend fun removeFromLists(profileId: String, ratingKey: String)

    @Transaction
    suspend fun clearAll() {
        clearEntries()
        clearSync()
        clearWatches()
        clearItems()
    }

    @Transaction
    suspend fun deleteProfile(profileId: String) {
        deleteProfileEntries(profileId)
        deleteProfileSync(profileId)
        deleteProfileWatches(profileId)
    }

    @Query("DELETE FROM PlexListEntry WHERE profileId = :profileId")
    suspend fun deleteProfileEntries(profileId: String)

    @Query("DELETE FROM PlexSync WHERE profileId = :profileId")
    suspend fun deleteProfileSync(profileId: String)

    @Query("DELETE FROM PlexWatchEntity WHERE profileId = :profileId")
    suspend fun deleteProfileWatches(profileId: String)

    @Upsert
    suspend fun upsertItems(items: List<PlexItemEntity>)

    @Upsert
    suspend fun upsertWatches(watches: List<PlexWatchEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntries(entries: List<PlexListEntry>)

    @Upsert
    suspend fun upsertSync(sync: PlexSync)

    @Query("DELETE FROM PlexListEntry WHERE profileId = :profileId AND listKey = :listKey")
    suspend fun deleteEntries(profileId: String, listKey: String)

    @Query("DELETE FROM PlexListEntry")
    suspend fun clearEntries()

    @Query("DELETE FROM PlexSync")
    suspend fun clearSync()

    @Query("DELETE FROM PlexWatchEntity")
    suspend fun clearWatches()

    @Query("DELETE FROM PlexItemEntity")
    suspend fun clearItems()
}
