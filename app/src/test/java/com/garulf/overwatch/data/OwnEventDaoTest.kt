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
class OwnEventDaoTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), OverwatchDatabase::class.java).build()
    private val dao = db.ownEventDao()

    @After
    fun close() = db.close()

    private fun row(key: String, postedAt: Long, firstSeenAt: Long? = null) =
        OwnEventEntity(key, "APPS", "Made-up $key", null, "com.example.$key", "app:com.example.$key", postedAt, firstSeenAt)

    private fun dbTest(block: suspend () -> Unit) = runBlocking { withTimeout(10_000) { block() } }

    @Test
    fun upsertReplacesByKeyAndListsNewestFirst() = dbTest {
        dao.upsert(row("a", 1))
        dao.upsert(row("b", 2))
        dao.upsert(row("a", 3))

        assertEquals(listOf("a" to 3L, "b" to 2L), dao.all().map { it.key to it.postedAt })
    }

    @Test
    fun markAllSeenStampsOnlyUnseenRows() = dbTest {
        dao.upsert(row("seen", 1, firstSeenAt = 5))
        dao.upsert(row("unseen", 2))

        dao.markAllSeen(9)

        assertEquals(mapOf("seen" to 5L, "unseen" to 9L), dao.all().associate { it.key to it.firstSeenAt })
    }

    @Test
    fun deleteSeenAtOrBeforeKeepsUnseenAndLaterRows() = dbTest {
        dao.upsert(row("expired", 1, firstSeenAt = 10))
        dao.upsert(row("later", 2, firstSeenAt = 11))
        dao.upsert(row("unseen", 3))

        dao.deleteSeenAtOrBefore(10)

        assertEquals(listOf("unseen", "later"), dao.all().map { it.key })
    }

    @Test
    fun keepNewestDropsTheOldest() = dbTest {
        (1..5).forEach { dao.upsert(row("r$it", it.toLong())) }

        dao.keepNewest(3)

        assertEquals(listOf("r5", "r4", "r3"), dao.all().map { it.key })
    }
}
