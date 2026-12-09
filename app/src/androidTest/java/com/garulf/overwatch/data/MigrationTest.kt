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

    private companion object {
        const val DB_NAME = "migration-test"
    }
}
