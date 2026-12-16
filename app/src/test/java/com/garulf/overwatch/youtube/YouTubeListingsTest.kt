package com.garulf.overwatch.youtube

import android.app.Application
import android.content.Intent
import android.database.MatrixCursor
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.youtube.play.YOUTUBE_TV_PACKAGE
import java.io.File
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
class YouTubeListingsTest {
    @get:Rule val folder = TemporaryFolder()
    private val prefs by lazy { PreferenceDataStoreFactory.create { File(folder.root, "library.preferences_pb") } }
    private val id = "abc-d_12345"
    private val url = watchUrl(id)
    private val other = ProfileId("other")
    private val rows = MatrixCursor(arrayOf("package_name", "intent_uri", "title", "author", "duration_millis"))

    private fun add(link: String?, title: String?, owner: String = YOUTUBE_TV_PACKAGE, length: Long? = null) {
        rows.addRow(arrayOf<Any?>(owner, link, title, null, length))
    }

    @Test
    fun onlyAValidatedVideoIdSurvivesTheIntent() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("$url&launch=launcher"))
            .setPackage("another.app").putExtra("extra", "ignored")
        assertEquals(id, listingVideoId(intent.toUri(Intent.URI_INTENT_SCHEME)))
        assertEquals(id, listingVideoId(intent.toUri(0)))
        assertEquals(id, listingVideoId(url))
        listOf(
            null, "", "intent://bad#Intent;not-an-extra;end", "$url&v=$id", "$url!",
            "https://www.youtube.com.example.org/watch?v=$id", "https://www.youtube.com@other.org/watch?v=$id",
            "https://www.youtube.com/playlist?list=$id", "http://www.youtube.com/watch?v=$id", "file:///watch?v=$id",
        ).forEach { assertNull(it, listingVideoId(it)) }
    }

    @Test
    fun accessRequiresBothPermissionAndCurrentProfileConsent() = runBlocking {
        var permission = false
        var queries = 0
        val reader = YouTubeListings(prefs, { permission }) { queries++; rows }
        reader.setEnabled(OWNER_PROFILE, true)
        assertNotNull(reader.load(OWNER_PROFILE).note)
        permission = true
        assertNotNull(reader.load(other).note)
        reader.setEnabled(OWNER_PROFILE, false)
        assertNotNull(reader.load(OWNER_PROFILE).note)
        assertEquals(0, queries)
    }

    @Test
    fun ignoresUnrelatedAndInvalidRowsAndKeepsRicherDuplicateInPlace() = runBlocking {
        add(url, "Other", "com.example")
        add(null, "No link")
        add(watchUrl("12345678901"), " ")
        add("https://www.youtube.com/feed/history", "History")
        add(url, "First")
        add(watchUrl("12345678902"), "Second")
        add(url, "First", length = 121_000)
        val reader = YouTubeListings(prefs, { true }) { rows }
        reader.setEnabled(other, true)
        val result = reader.load(other)
        assertNull(result.note)
        assertEquals(listOf(id, "12345678902"), result.videos.map { it.videoId })
        assertEquals(121_000L, result.videos.first().durationMs)
        assertNull(result.videos.first().channelTitle)
        assertTrue(rows.isClosed)
    }

    @Test
    fun providerChangesRefreshBothShelvesAndRecheckProfileConsent() = runBlocking {
        val updates = Channel<Unit>(Channel.UNLIMITED)
        var permission = true
        var reads = 0
        val reader = YouTubeListings(
            prefs, { permission },
            channels = {
                MatrixCursor(arrayOf("_id", "package_name", "system_channel_key")).apply {
                    addRow(arrayOf<Any?>(1, YOUTUBE_TV_PACKAGE, "yt_457"))
                    addRow(arrayOf<Any?>(2, YOUTUBE_TV_PACKAGE, "yt_158"))
                }
            },
            changes = updates.receiveAsFlow(),
        ) {
            MatrixCursor(arrayOf("package_name", "intent_uri", "title", "channel_id")).apply {
                if (++reads > 1) {
                    addRow(arrayOf<Any?>(YOUTUBE_TV_PACKAGE, url, "From a subscription", 1))
                    addRow(arrayOf<Any?>(YOUTUBE_TV_PACKAGE, watchUrl("12345678902"), "Recommended", 2))
                }
            }
        }
        withTimeout(5_000) {
            val results = reader.observe(other).produceIn(this)
            try {
                assertTrue(results.receive().allVideos.isEmpty())
                reader.setEnabled(other, true)
                updates.send(Unit)
                assertNotNull(results.receive().note)
                updates.send(Unit)
                val loaded = results.receive()
                assertEquals(id, loaded.subscriptions.single().videoId)
                assertEquals("12345678902", loaded.videos.single().videoId)
                assertEquals(2, loaded.allVideos.size)
                permission = false
                updates.send(Unit)
                assertTrue(results.receive().allVideos.isEmpty())
                assertEquals(2, reads)
                reader.setEnabled(other, false)
                assertTrue(results.receive().note.orEmpty().contains("Turn on"))
            } finally {
                results.cancel()
            }
        }
    }

    @Test
    fun revokingPermissionDuringAQueryDiscardsEveryShelf() = runBlocking {
        add(url, "From YouTube")
        var allowed = true
        val reader = YouTubeListings(prefs, { allowed }) {
            allowed = false
            rows
        }
        reader.setEnabled(other, true)
        val result = reader.load(other)
        assertTrue(result.allVideos.isEmpty())
        assertNotNull(result.note)
        assertTrue(rows.isClosed)
    }

    @Test
    fun inaccessibleChannelTableStillAllowsPreviewPrograms() = runBlocking {
        add(url, "From YouTube")
        val reader = YouTubeListings(prefs, { true }, channels = { throw SecurityException() }) { rows }
        reader.setEnabled(other, true)
        val loaded = reader.load(other)
        assertEquals(id, loaded.videos.single().videoId)
        assertTrue(loaded.subscriptions.isEmpty())
        assertTrue(rows.isClosed)
    }

    @Test
    fun revokedPermissionAndMissingProviderAreRecoverable() = runBlocking {
        val reader = YouTubeListings(prefs, { true }) { throw SecurityException() }
        reader.setEnabled(other, true)
        assertTrue(reader.load(other).videos.isEmpty())
        assertNotNull(YouTubeListings(prefs, { true }) { null }.load(other).note)
    }
}
