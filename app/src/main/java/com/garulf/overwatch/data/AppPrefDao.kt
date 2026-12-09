package com.garulf.overwatch.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.garulf.overwatch.backup.AppPrefStore
import kotlinx.coroutines.flow.Flow

@Dao
interface AppPrefDao : AppPrefStore {
    @Query("SELECT * FROM AppPref WHERE profileId = :profileId")
    fun observe(profileId: String): Flow<List<AppPref>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(pref: AppPref)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(prefs: List<AppPref>)

    @Query("SELECT * FROM AppPref")
    override suspend fun all(): List<AppPref>

    @Query("DELETE FROM AppPref WHERE profileId = :profileId")
    suspend fun deleteProfile(profileId: String)

    @Transaction
    override suspend fun replaceProfile(profileId: String, prefs: List<AppPref>) {
        deleteProfile(profileId)
        upsertAll(prefs)
    }
}
