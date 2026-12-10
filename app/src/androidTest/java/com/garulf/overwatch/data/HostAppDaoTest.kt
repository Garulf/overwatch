package com.garulf.overwatch.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class HostAppDaoTest {
    private lateinit var db: OverwatchDatabase
    private lateinit var dao: HostAppDao

    @Before
    fun open() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, OverwatchDatabase::class.java).build()
        dao = db.hostAppDao()
    }

    @After
    fun close() = db.close()

    private fun app(host: String, id: String, position: Int) = HostAppEntity(host, id, "App $id", hdr = false, position = position)

    @Test
    fun replaceSwapsRowsAndWritesSync() = runBlocking {
        dao.replace("host-a", listOf(app("host-a", "1", 1), app("host-a", "2", 0)), 10)
        assertEquals(listOf("2", "1"), dao.observe("host-a").first().map { it.appId })
        dao.replace("host-a", listOf(app("host-a", "3", 0)), 20)
        assertEquals(listOf("3"), dao.observe("host-a").first().map { it.appId })
        assertEquals(20L, dao.fetchedAt("host-a", "host:apps"))
    }

    @Test
    fun clearRemovesOnlyThatHost() = runBlocking {
        dao.replace("host-a", listOf(app("host-a", "1", 0)), 10)
        dao.replace("host-b", listOf(app("host-b", "1", 0)), 10)
        dao.clear("host-a")
        assertEquals(emptyList<HostAppEntity>(), dao.observe("host-a").first())
        assertNull(dao.fetchedAt("host-a", "host:apps"))
        assertEquals(1, dao.observe("host-b").first().size)
        assertEquals(10L, dao.fetchedAt("host-b", "host:apps"))
    }
}
