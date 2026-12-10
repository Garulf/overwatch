package com.garulf.overwatch.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.plex.ListKeys
import com.garulf.overwatch.plex.PlexCache
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.RoomPlexCache
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class PlexDaoTest {
    private lateinit var db: OverwatchDatabase
    private lateinit var cache: PlexCache

    @Before
    fun open() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, OverwatchDatabase::class.java).build()
        cache = RoomPlexCache(db.plexDao())
    }

    @After
    fun close() = db.close()

    private fun item(key: String, viewOffsetMs: Long = 0) = PlexItem(
        ratingKey = key, kind = PlexKind.MOVIE, title = "Title $key", titleSort = null, year = null, summary = null,
        thumb = null, art = null, durationMs = null, addedAt = null, sectionKey = null, parentRatingKey = null,
        grandparentRatingKey = null, parentTitle = null, grandparentTitle = null, grandparentThumb = null,
        grandparentArt = null, index = null, parentIndex = null, leafCount = null, childCount = null,
        resolution = null, viewOffsetMs = viewOffsetMs, viewCount = 0, lastViewedAt = null, viewedLeafCount = null,
    )

    @Test
    fun replaceListKeepsOrder() = runBlocking {
        cache.replaceList("owner", ListKeys.CONTINUE, listOf(item("c"), item("a"), item("b")), 10)
        assertEquals(listOf("c", "a", "b"), cache.observeList("owner", ListKeys.CONTINUE).first()?.map { it.ratingKey })
        cache.replaceList("owner", ListKeys.CONTINUE, listOf(item("b"), item("c")), 20)
        assertEquals(listOf("b", "c"), cache.observeList("owner", ListKeys.CONTINUE).first()?.map { it.ratingKey })
        assertEquals(20L, cache.fetchedAt("owner", ListKeys.CONTINUE))
    }

    @Test
    fun neverSyncedListIsNull() = runBlocking {
        assertNull(cache.observeList("owner", ListKeys.CONTINUE).first())
    }

    @Test
    fun watchStateIsPerProfile() = runBlocking {
        cache.replaceList("owner", ListKeys.CONTINUE, listOf(item("m", viewOffsetMs = 1_000)), 1)
        cache.replaceList("guest", ListKeys.CONTINUE, listOf(item("m", viewOffsetMs = 9_000)), 1)
        assertEquals(1_000L, cache.observeItem("owner", "m").first()?.viewOffsetMs)
        assertEquals(9_000L, cache.observeItem("guest", "m").first()?.viewOffsetMs)
    }

    @Test
    fun clearAllEmptiesTheCache() = runBlocking {
        cache.replaceList("owner", ListKeys.CONTINUE, listOf(item("a")), 1)
        cache.clearAll()
        assertNull(cache.observeList("owner", ListKeys.CONTINUE).first())
        assertNull(cache.observeItem("owner", "a").first())
    }

    @Test
    fun titleOfReadsTheStoredItem() = runBlocking {
        cache.replaceList("owner", ListKeys.CONTINUE, listOf(item("a")), 1)
        val row = db.plexDao().titleOf("a")
        assertEquals("Title a", row?.title)
        assertEquals(PlexKind.MOVIE, row?.kind)
        assertNull(db.plexDao().titleOf("missing"))
    }
}
