package com.garulf.overwatch.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

const val MATCH_SOURCE_STORE = "store"
const val MATCH_SOURCE_MANUAL = "manual"

/**
 * Which Steam game a host app is, keyed by its normalized title. [steamAppId] is null for a search that found
 * nothing, or, in a manual row, for a pin meaning "no Steam art".
 */
@Entity
data class HostAppSteamMatch(
    @PrimaryKey val title: String,
    val steamAppId: Int?,
    val source: String,
    val matchedAt: Long,
)

@Dao
interface HostAppSteamMatchDao {
    @Query("SELECT * FROM HostAppSteamMatch")
    fun observeAll(): Flow<List<HostAppSteamMatch>>

    @Query("SELECT * FROM HostAppSteamMatch")
    suspend fun all(): List<HostAppSteamMatch>

    @Query("SELECT * FROM HostAppSteamMatch WHERE title = :title")
    suspend fun find(title: String): HostAppSteamMatch?

    @Query("DELETE FROM HostAppSteamMatch WHERE source = '$MATCH_SOURCE_MANUAL'")
    suspend fun deleteManual()

    @Upsert
    suspend fun upsert(match: HostAppSteamMatch)

    @Transaction
    suspend fun replaceManual(matches: List<HostAppSteamMatch>) {
        deleteManual()
        matches.forEach { upsert(it) }
    }

    @Query("DELETE FROM HostAppSteamMatch WHERE title = :title")
    suspend fun delete(title: String)
}
