package com.garulf.overwatch.data

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        LaunchStat::class, AppPref::class, PlexItemEntity::class, PlexWatchEntity::class,
        PlexListEntry::class, PlexSync::class, PlayDefaultEntity::class,
        SteamGameEntity::class, SteamAssetsEntity::class, HostAppEntity::class, GameSync::class,
        YouTubeChannelEntity::class, YouTubeVideoEntity::class, HostAppSteamMatch::class,
        SteamStoreInfoEntity::class, SteamTagEntity::class, OwnEventEntity::class,
    ],
    version = 7,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5), AutoMigration(from = 5, to = 6), AutoMigration(from = 6, to = 7),
    ],
)
abstract class OverwatchDatabase : RoomDatabase() {
    abstract fun launchDao(): LaunchDao
    abstract fun appPrefDao(): AppPrefDao
    abstract fun plexDao(): PlexDao
    abstract fun playDefaultDao(): PlayDefaultDao
    abstract fun steamDao(): SteamDao
    abstract fun hostAppDao(): HostAppDao
    abstract fun youtubeDao(): YouTubeDao
    abstract fun hostAppSteamMatchDao(): HostAppSteamMatchDao
    abstract fun ownEventDao(): OwnEventDao
}
