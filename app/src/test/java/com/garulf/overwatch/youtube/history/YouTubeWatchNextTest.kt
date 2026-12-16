package com.garulf.overwatch.youtube.history

import android.app.Application
import android.database.MatrixCursor
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.youtube.play.YOUTUBE_TV_PACKAGE
import com.garulf.overwatch.youtube.watchUrl
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class YouTubeWatchNextTest {
    @get:Rule val folder = TemporaryFolder()
    private val prefs by lazy { PreferenceDataStoreFactory.create { File(folder.root, "library.preferences_pb") } }
    private val rows = MatrixCursor(
        arrayOf(
            "package_name", "watch_next_type", "intent_uri", "title", "author",
            "duration_millis", "last_playback_position_millis", "last_engagement_time_utc_millis",
        ),
    )
    private val url = watchUrl("abc-d_12345")

    private fun add(
        link: String? = url,
        owner: String = YOUTUBE_TV_PACKAGE,
        type: Int? = 0,
        title: String? = " Video ",
        author: String? = null,
        duration: Long? = 60_000,
        position: Long? = 12_000,
        watchedAt: Long? = 200,
    ) {
        rows.addRow(arrayOf<Any?>(owner, type, link, title, author, duration, position, watchedAt))
    }

    private suspend fun read(): List<HistoryEntry> {
        val source = YouTubeWatchNext(prefs, { true }, flowOf(Unit)) { rows }
        source.setEnabled(OWNER_PROFILE, true)
        return source.observe(OWNER_PROFILE).first()
    }

    @Test
    fun requiresProfileConsentAndPermissionBeforeRegisteringOrReading() = runBlocking {
        var granted = false
        var observers = 0
        var queries = 0
        val changes = flow { observers++; emit(Unit) }
        val source = YouTubeWatchNext(prefs, { granted }, changes) { queries++; rows }
        assertFalse(source.enabled(OWNER_PROFILE).first())
        source.setEnabled(OWNER_PROFILE, true)
        assertTrue(source.enabled(OWNER_PROFILE).first())
        assertTrue(source.observe(OWNER_PROFILE).first().isEmpty())
        granted = true
        assertTrue(source.observe(ProfileId("other")).first().isEmpty())
        source.setEnabled(OWNER_PROFILE, false)
        assertTrue(source.observe(OWNER_PROFILE).first().isEmpty())
        assertEquals(0, observers)
        assertEquals(0, queries)
    }

    @Test
    fun dropsTheRowsAndStopsQueryingWhenPermissionIsRevoked() = runBlocking {
        add()
        var granted = true
        var queries = 0
        val changes = flow {
            emit(Unit)
            granted = false
            emit(Unit)
        }
        val source = YouTubeWatchNext(prefs, { granted }, changes) { queries++; rows }
        source.setEnabled(OWNER_PROFILE, true)
        val results = withTimeout(5_000) { source.observe(OWNER_PROFILE).take(2).toList() }
        assertEquals(listOf(1, 0), results.map { it.size })
        assertEquals(1, queries)
        assertTrue(rows.isClosed)
    }

    @Test
    fun revokingPermissionDuringAQueryDiscardsItsResult() = runBlocking {
        add()
        var granted = true
        val source = YouTubeWatchNext(prefs, { granted }, flowOf(Unit)) {
            granted = false
            rows
        }
        source.setEnabled(OWNER_PROFILE, true)
        assertTrue(source.observe(OWNER_PROFILE).first().isEmpty())
        assertTrue(rows.isClosed)
    }

    @Test
    fun onlyAcceptsYouTubeContinueProgramsWithPlayableLinksAndValidProgress() = runBlocking {
        add(owner = "other.app")
        add(type = null)
        add(type = 1)
        add(type = 2)
        add(type = 3)
        add(link = null)
        add(link = "https://www.youtube.com/feed/history")
        add(link = "https://example.org/watch?v=abc-d_12345")
        add(title = " ")
        add(title = "a".repeat(1_025))
        add(author = "a".repeat(513))
        add(duration = null)
        add(duration = MAX_PLAYBACK_MS + 1)
        add(position = null)
        add(position = 0)
        add(position = 60_001)
        add(watchedAt = null)
        add(watchedAt = 0)
        assertTrue(read().isEmpty())
        assertTrue(rows.isClosed)
    }

    @Test
    fun keepsTheNewestValidProgressForEachVideoAndSortsByEngagement() = runBlocking {
        add(watchedAt = 100)
        add(link = watchUrl("12345678901"), watchedAt = 200)
        add(watchedAt = 300, position = 24_000, author = " Channel ")
        add(watchedAt = 250)
        add(watchedAt = 400, position = 0)
        val entries = read()
        assertEquals(listOf(300L, 200L), entries.map { it.watchedAt })
        val latest = entries.first()
        assertEquals("abc-d_12345", latest.video.videoId)
        assertEquals("Video", latest.video.title)
        assertEquals("Channel", latest.video.channelTitle)
        assertEquals(24_000L, latest.positionMs)
        assertEquals(60_000L, latest.durationMs)
        assertNull(entries.last().video.channelTitle)
        assertTrue(rows.isClosed)
    }

    @Test
    fun keepsAtMostOneHundredVideosEvenWhenTheNewestComesLast() = runBlocking {
        for (index in 1..110) add(link = watchUrl(index.toString().padStart(11, '0')), watchedAt = index.toLong())
        val entries = read()
        assertEquals(100, entries.size)
        assertEquals(110L, entries.first().watchedAt)
        assertEquals(11L, entries.last().watchedAt)
    }

    @Test
    fun providerFailuresClearStaleRowsAndAllowLaterRefreshes() = runBlocking {
        add()
        var attempts = 0
        val source = YouTubeWatchNext(prefs, { true }, flowOf(Unit, Unit, Unit, Unit)) {
            when (++attempts) {
                1 -> null
                2 -> rows
                3 -> throw SecurityException()
                else -> throw IllegalArgumentException()
            }
        }
        source.setEnabled(OWNER_PROFILE, true)
        val results = withTimeout(5_000) { source.observe(OWNER_PROFILE).take(3).toList() }
        assertEquals(listOf(0, 1, 0), results.map { it.size })
    }
}
