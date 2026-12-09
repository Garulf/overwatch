package com.garulf.overwatch.data

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        LaunchStat::class, AppPref::class, PlexItemEntity::class, PlexWatchEntity::class,
        PlexListEntry::class, PlexSync::class, PlayDefaultEntity::class,
    ],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class OverwatchDatabase : RoomDatabase() {
    abstract fun launchDao(): LaunchDao
    abstract fun appPrefDao(): AppPrefDao
    abstract fun plexDao(): PlexDao
    abstract fun playDefaultDao(): PlayDefaultDao
}
