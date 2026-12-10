package com.garulf.overwatch.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class YouTubeDaoTest {
    private lateinit var db: OverwatchDatabase
    private lateinit var dao: YouTubeDao

    @Before
    fun open() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, OverwatchDatabase::class.java).build()
        dao = db.youtubeDao()
    }

    @After
    fun close() = db.close()

    private fun video(id: String, channel: String, at: Long) = YouTubeVideoEntity(id, channel, "Title $id", at)

    @Test
    fun observeVideosJoinsChannelTitle() = runBlocking {
        dao.replaceVideos("a", "Channel A", listOf(video("v1", "a", 10), video("v2", "a", 20)), 100)
        dao.replaceVideos("b", null, listOf(video("v3", "b", 20)), 100)
        val rows = dao.observeVideos(listOf("a", "b")).first()
        assertEquals(listOf("v2", "v3", "v1"), rows.map { it.videoId })
        assertEquals(listOf("Channel A", null, "Channel A"), rows.map { it.channelTitle })
    }

    @Test
    fun replaceVideosSwapsOnlyThatChannel() = runBlocking {
        dao.replaceVideos("a", "A", listOf(video("v1", "a", 10)), 100)
        dao.replaceVideos("b", "B", listOf(video("v2", "b", 10)), 100)
        dao.replaceVideos("a", null, listOf(video("v3", "a", 30)), 200)
        assertEquals(listOf("v3", "v2"), dao.observeVideos(listOf("a", "b")).first().map { it.videoId })
        assertEquals(YouTubeChannelEntity("a", "A", 200, 200, false), dao.channels(listOf("a")).single())
    }

    @Test
    fun markFailedKeepsTitleAndSuccess() = runBlocking {
        dao.replaceVideos("a", "A", listOf(video("v1", "a", 10)), 100)
        dao.markFailed("a", 300)
        assertEquals(YouTubeChannelEntity("a", "A", 300, 100, true), dao.channels(listOf("a")).single())
        assertEquals(listOf("v1"), dao.observeVideos(listOf("a")).first().map { it.videoId })
    }

    @Test
    fun seedTitlesFillsOnlyMissingTitles() = runBlocking {
        dao.replaceVideos("a", "Kept", emptyList(), 100)
        dao.seedTitles(listOf(YouTubeChannelEntity("a", "Other", null, null, false), YouTubeChannelEntity("b", "New", null, null, false)))
        assertEquals(listOf("Kept", "New"), dao.channels(listOf("a", "b")).sortedBy { it.channelId }.map { it.title })
    }

    @Test
    fun pruneExceptKeepsListed() = runBlocking {
        dao.replaceVideos("a", "A", listOf(video("v1", "a", 10)), 100)
        dao.replaceVideos("b", "B", listOf(video("v2", "b", 10)), 100)
        dao.pruneExcept(listOf("b"))
        assertEquals(listOf("b"), dao.channels(listOf("a", "b")).map { it.channelId })
        assertEquals(listOf("v2"), dao.observeVideos(listOf("a", "b")).first().map { it.videoId })
        dao.pruneExcept(emptyList())
        assertTrue(dao.channels(listOf("a", "b")).isEmpty())
    }

    @Test
    fun videoTitleReadsTheStoredVideo() = runBlocking {
        dao.replaceVideos("a", "A", listOf(video("v1", "a", 10)), 100)
        assertEquals("Title v1", dao.videoTitle("v1"))
        assertNull(dao.videoTitle("missing"))
    }
}
