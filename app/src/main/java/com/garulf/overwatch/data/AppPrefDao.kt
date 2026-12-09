package com.garulf.overwatch.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AppPrefDao {
    @Query("SELECT * FROM AppPref WHERE profileId = :profileId")
    fun observe(profileId: String): Flow<List<AppPref>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(pref: AppPref)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(prefs: List<AppPref>)
}
