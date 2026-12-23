package com.garulf.overwatch.data

import android.app.Application
import androidx.room.Room
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LaunchDaoTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), OverwatchDatabase::class.java).build()
    private val dao = db.launchDao()

    @After
    fun close() = db.close()

    private fun dbTest(block: suspend () -> Unit) = runBlocking { withTimeout(10_000) { block() } }

    @Test
    fun launchesElsewhereOnlyMoveTheTimeForwardAndAreNotCounted() = dbTest {
        dao.recordLaunch("owner", "app:here", 20)
        dao.recordLaunchElsewhere("owner", "app:here", 10)
        assertEquals(LaunchStat("owner", "app:here", 20, 1), dao.latest("owner"))
        dao.recordLaunchElsewhere("owner", "app:here", 30)
        assertEquals(LaunchStat("owner", "app:here", 30, 1), dao.latest("owner"))
        dao.recordLaunchElsewhere("owner", "app:there", 40)
        assertEquals(LaunchStat("owner", "app:there", 40, 0), dao.latest("owner"))
        dao.recordLaunch("owner", "app:there", 50)
        assertEquals(LaunchStat("owner", "app:there", 50, 1), dao.latest("owner"))
    }

    @Test
    fun newestListsOnePersonsLatestLaunches() = dbTest {
        dao.recordLaunch("owner", "app:old", 1)
        dao.recordLaunch("owner", "app:b", 2)
        dao.recordLaunch("owner", "app:a", 2)
        dao.recordLaunch("guest", "app:other", 3)
        assertEquals(listOf("app:a", "app:b"), dao.newest("owner", 2).map { it.itemKey })
    }
}
