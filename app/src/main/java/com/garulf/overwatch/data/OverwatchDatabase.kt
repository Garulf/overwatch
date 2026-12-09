package com.garulf.overwatch.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [LaunchStat::class, AppPref::class], version = 1, exportSchema = true)
abstract class OverwatchDatabase : RoomDatabase() {
    abstract fun launchDao(): LaunchDao
    abstract fun appPrefDao(): AppPrefDao
}
