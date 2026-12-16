package com.garulf.overwatch.youtube.history

import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import java.io.DataOutputStream
import java.io.IOException
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class YouTubeHistoryTest {
    @get:Rule val files = TemporaryFolder()
    private val owner = OWNER_PROFILE
    private val guest = ProfileId("guest")

    private fun entry(id: Int) = HistoryEntry(
        video = YouTubeVideo(id.toString().padStart(11, '0'), ChannelId(""), null, "Video $id", 0, 60_000),
        positionMs = 15_000,
        durationMs = 60_000,
        watchedAt = id.toLong(),
    )

    @Test
    fun disabledByDefaultAndRestoredPerProfileWithDuration() = runTest {
        val history = YouTubeHistory(files.root, this)
        val observed = history.observe(owner)
        history.record(owner, entry(1))
        assertEquals(HistoryState(), history.current(owner))
        assertTrue(files.root.listFiles().orEmpty().isEmpty())
        history.setEnabled(owner, true)
        history.record(owner, entry(2))
        history.record(guest, entry(3))
        assertEquals(listOf(entry(2)), observed.value.entries)
        val restored = YouTubeHistory(files.root, this)
        assertTrue(restored.current(owner).enabled)
        assertEquals(listOf(entry(2)), restored.current(owner).entries)
        assertEquals(HistoryState(), restored.current(guest))
    }

    @Test
    fun versionOneKeepsProgressWithoutEnablingLookup() = runTest {
        YouTubeHistory(files.root, this).setEnabled(owner, true)
        val saved = entry(1)
        DataOutputStream(files.root.listFiles()!!.single().outputStream()).use { output ->
            output.writeInt(1)
            output.writeInt(1)
            output.writeUTF(saved.video.videoId)
            output.writeUTF(saved.video.channelId.value)
            output.writeUTF(saved.video.channelTitle.orEmpty())
            output.writeUTF(saved.video.title)
            output.writeLong(saved.video.publishedAt)
            output.writeLong(saved.video.durationMs ?: 0L)
            output.writeLong(saved.positionMs)
            output.writeLong(saved.durationMs)
            output.writeLong(saved.watchedAt)
        }
        val history = YouTubeHistory(files.root, this)
        val expected = HistoryState(enabled = true, entries = listOf(saved))
        assertEquals(expected, history.current(owner))
        history.setLookupEnabled(owner, true)
        assertEquals(expected.copy(lookupEnabled = true), YouTubeHistory(files.root, this).current(owner))
    }

    @Test
    fun lookupIsOptionalPerProfileAndChangingItRejectsLateWrites() = runTest {
        val history = YouTubeHistory(files.root, this)
        history.setLookupEnabled(owner, true)
        assertEquals(HistoryState(), history.current(owner))
        assertTrue(files.root.listFiles().orEmpty().isEmpty())
        history.setEnabled(owner, true)
        history.setEnabled(guest, true)
        val before = history.current(owner)
        assertFalse(before.lookupEnabled)
        history.setLookupEnabled(owner, true)
        val enabled = history.current(owner)
        assertEquals(before.copy(lookupEnabled = true, generation = before.generation + 1), enabled)
        history.setLookupEnabled(owner, true)
        assertEquals(enabled, history.current(owner))
        history.record(owner, entry(1), before.generation)
        history.record(owner, entry(2), enabled.generation)
        val restored = YouTubeHistory(files.root, this)
        assertTrue(restored.current(owner).lookupEnabled)
        assertFalse(restored.current(guest).lookupEnabled)
        history.setLookupEnabled(owner, false)
        history.record(owner, entry(3), enabled.generation)
        val disabled = YouTubeHistory(files.root, this).current(owner)
        assertFalse(disabled.lookupEnabled)
        assertEquals(listOf(entry(2)), disabled.entries)
    }

    @Test
    fun mostRecentFirstUpdatesByVideoIdAndKeepsOnlyTheLastHundred() = runTest {
        val history = YouTubeHistory(files.root, this)
        history.setEnabled(owner, true)
        repeat(101) { history.record(owner, entry(it)) }
        val replay = entry(50).copy(positionMs = 25_000, watchedAt = 102)
        history.record(owner, replay)
        val records = YouTubeHistory(files.root, this).current(owner).entries
        assertEquals(100, records.size)
        assertEquals(replay, records.first())
        assertEquals(entry(100), records[1])
        assertEquals(entry(1), records.last())
        assertEquals(100, records.distinctBy { it.video.videoId }.size)
    }

    @Test
    fun clearAndOptOutRejectLateWritesAndProfileRemovalErasesTheFile() = runTest {
        val history = YouTubeHistory(files.root, this)
        history.setEnabled(owner, true)
        history.setEnabled(guest, true)
        history.setLookupEnabled(owner, true)
        history.record(owner, entry(1))
        history.record(guest, entry(2))
        val old = history.current(owner)
        history.clear(owner)
        history.record(owner, entry(3), old.generation)
        assertTrue(history.current(owner).enabled)
        assertTrue(history.current(owner).lookupEnabled)
        assertTrue(history.current(owner).entries.isEmpty())
        val generation = history.current(owner).generation
        history.record(owner, entry(4), generation)
        history.setEnabled(owner, false)
        history.setEnabled(owner, true)
        history.record(owner, entry(5), generation)
        assertTrue(history.current(owner).entries.isEmpty())
        assertFalse(history.current(owner).lookupEnabled)
        history.setLookupEnabled(owner, true)
        history.remove(owner)
        assertFalse(history.current(owner).lookupEnabled)
        val restored = YouTubeHistory(files.root, this)
        assertEquals(HistoryState(), restored.current(owner))
        assertEquals(listOf(entry(2)), restored.current(guest).entries)
        assertEquals(1, files.root.listFiles().orEmpty().size)
    }

    @Test
    fun parallelRecordsDoNotOverwriteOtherVideosOrAcceptInvalidPositions() = runTest {
        val history = YouTubeHistory(files.root, this)
        history.setEnabled(owner, true)
        kotlinx.coroutines.coroutineScope {
            repeat(10) { launch { history.record(owner, entry(it)) } }
        }
        history.record(owner, entry(11).copy(positionMs = -1))
        history.record(owner, entry(12).copy(durationMs = 1_000))
        history.record(owner, entry(13).copy(video = entry(13).video.copy(videoId = "../bad")))
        assertEquals((0..9).map(::entry).toSet(), history.current(owner).entries.toSet())
    }

    @Test
    fun failedSaveDoesNotPublishAnOptInAndCorruptHistoryDefaultsToDisabled() = runTest {
        val blocked = files.newFile()
        val broken = YouTubeHistory(blocked, this)
        try {
            broken.setEnabled(owner, true)
            fail("Cannot write to a regular file as a directory")
        } catch (_: IOException) {
            assertFalse(broken.current(owner).enabled)
        }
        val directory = files.newFolder()
        val working = YouTubeHistory(directory, this)
        working.setEnabled(owner, true)
        directory.listFiles()!!.single().writeBytes(byteArrayOf(0, 1))
        assertEquals(HistoryState(), YouTubeHistory(directory, this).current(owner))
    }

    @Test
    fun resumeOmitsVeryShortStartsAndFinishedVideos() {
        assertFalse(entry(1).copy(positionMs = 4_999).canResume)
        assertTrue(entry(1).copy(positionMs = 5_000).canResume)
        assertTrue(entry(1).copy(positionMs = 54_999).canResume)
        assertFalse(entry(1).copy(positionMs = 55_000).canResume)
    }
}
