package com.garulf.overwatch.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        OverwatchDatabase::class.java,
    )

    @Test
    fun migrate1To2KeepsLaunchStats() {
        helper.createDatabase(DB_NAME, 1).apply {
            execSQL("INSERT INTO LaunchStat (profileId, itemKey, lastLaunchedAt, launchCount) VALUES ('owner', 'app:pkg.a', 100, 3)")
            close()
        }
        val migrated = helper.runMigrationsAndValidate(DB_NAME, 2, true)
        migrated.query("SELECT launchCount FROM LaunchStat WHERE itemKey = 'app:pkg.a'").use {
            it.moveToFirst()
            assertEquals(3, it.getInt(0))
        }
    }

    @Test
    fun migrate2To3KeepsPlexAndLaunchStats() {
        helper.createDatabase(DB_NAME, 2).apply {
            execSQL("INSERT INTO LaunchStat (profileId, itemKey, lastLaunchedAt, launchCount) VALUES ('owner', 'plex:7', 100, 2)")
            execSQL("INSERT INTO PlexSync (profileId, listKey, fetchedAt) VALUES ('owner', 'continue', 50)")
            execSQL("INSERT INTO PlayDefaultEntity (profileId, itemKey, option) VALUES ('owner', 'plex:7', 'RESUME')")
            close()
        }
        val migrated = helper.runMigrationsAndValidate(DB_NAME, 3, true)
        migrated.query("SELECT launchCount FROM LaunchStat WHERE itemKey = 'plex:7'").use {
            it.moveToFirst()
            assertEquals(2, it.getInt(0))
        }
        migrated.query("SELECT fetchedAt FROM PlexSync WHERE listKey = 'continue'").use {
            it.moveToFirst()
            assertEquals(50L, it.getLong(0))
        }
        migrated.query("SELECT COUNT(*) FROM PlayDefaultEntity").use {
            it.moveToFirst()
            assertEquals(1, it.getInt(0))
        }
        migrated.query("SELECT COUNT(*) FROM GameSync").use {
            it.moveToFirst()
            assertEquals(0, it.getInt(0))
        }
    }

    @Test
    fun migrate3To4KeepsSteamAndLaunchStats() {
        helper.createDatabase(DB_NAME, 3).apply {
            execSQL("INSERT INTO LaunchStat (profileId, itemKey, lastLaunchedAt, launchCount) VALUES ('owner', 'steam:440', 100, 4)")
            execSQL("INSERT INTO SteamGameEntity (profileId, appId, name, playtimeForeverMin, playtime2WeeksMin, lastPlayedAt) VALUES ('owner', 440, 'Game', 60, 0, NULL)")
            close()
        }
        val migrated = helper.runMigrationsAndValidate(DB_NAME, 4, true)
        migrated.query("SELECT launchCount FROM LaunchStat WHERE itemKey = 'steam:440'").use {
            it.moveToFirst()
            assertEquals(4, it.getInt(0))
        }
        migrated.query("SELECT COUNT(*) FROM SteamGameEntity").use {
            it.moveToFirst()
            assertEquals(1, it.getInt(0))
        }
        migrated.query("SELECT COUNT(*) FROM YouTubeVideoEntity").use {
            it.moveToFirst()
            assertEquals(0, it.getInt(0))
        }
    }

    @Test
    fun migrate5To6KeepsSteamGamesAndAddsStoreTables() {
        helper.createDatabase(DB_NAME, 5).apply {
            execSQL("INSERT INTO LaunchStat (profileId, itemKey, lastLaunchedAt, launchCount) VALUES ('owner', 'steam:440', 100, 4)")
            execSQL("INSERT INTO SteamGameEntity (profileId, appId, name, playtimeForeverMin, playtime2WeeksMin, lastPlayedAt) VALUES ('owner', 440, 'Game', 60, 0, NULL)")
            close()
        }
        val migrated = helper.runMigrationsAndValidate(DB_NAME, 6, true)
        migrated.query("SELECT COUNT(*) FROM SteamGameEntity").use {
            it.moveToFirst()
            assertEquals(1, it.getInt(0))
        }
        migrated.query("SELECT launchCount FROM LaunchStat WHERE itemKey = 'steam:440'").use {
            it.moveToFirst()
            assertEquals(4, it.getInt(0))
        }
        migrated.execSQL(
            "INSERT INTO SteamStoreInfoEntity (appId, description, developers, publishers, franchises, releasedAt, reviewPercent, reviewLabel, tags, controller, fetchedAt) " +
                "VALUES (440, 'Hats', 'Valve', 'Valve', '', NULL, 91, 'Very Positive', '1:100', 'FULL', 1)",
        )
        migrated.execSQL("INSERT INTO SteamTagEntity (tagId, name) VALUES (1, 'Shooter')")
        migrated.query("SELECT COUNT(*) FROM SteamStoreInfoEntity").use {
            it.moveToFirst()
            assertEquals(1, it.getInt(0))
        }
    }

    @Test
    fun migrate6To7AddsOwnEventsAndKeepsLaunchStats() {
        helper.createDatabase(DB_NAME, 6).apply {
            execSQL("INSERT INTO LaunchStat (profileId, itemKey, lastLaunchedAt, launchCount) VALUES ('owner', 'app:pkg.b', 100, 5)")
            close()
        }
        val migrated = helper.runMigrationsAndValidate(DB_NAME, 7, true)
        migrated.query("SELECT launchCount FROM LaunchStat WHERE itemKey = 'app:pkg.b'").use {
            it.moveToFirst()
            assertEquals(5, it.getInt(0))
        }
        migrated.execSQL(
            "INSERT INTO OwnEventEntity (`key`, family, title, body, packageName, target, postedAt, firstSeenAt) " +
                "VALUES ('backup:import', 'BACKUP', 'Backup imported', NULL, NULL, 'backup', 200, NULL)",
        )
        migrated.query("SELECT COUNT(*) FROM OwnEventEntity").use {
            it.moveToFirst()
            assertEquals(1, it.getInt(0))
        }
    }

    private companion object {
        const val DB_NAME = "migration-test"
    }
}
