package com.garulf.overwatch.plex

import com.garulf.overwatch.plex.ui.FakePlexLibrary
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlexWorkerTest {
    private val owner = ProfileId("owner")
    private val first = ProfileId("p00000001")
    private val second = ProfileId("p00000002")

    private class RecordingLibrary(private val onContinue: (ProfileId, FakePlexLibrary) -> Unit = { _, _ -> }) {
        val fake = FakePlexLibrary()
        val continued = mutableListOf<ProfileId>()
        val librariesFor = mutableListOf<ProfileId>()

        val library = object : PlexLibrary by fake {
            override suspend fun refreshContinue(profile: ProfileId, maxAgeMs: Long) {
                assertEquals(0L, maxAgeMs)
                continued += profile
                onContinue(profile, fake)
            }

            override suspend fun refreshLibraries(profile: ProfileId, maxAgeMs: Long) {
                librariesFor += profile
            }
        }
    }

    @Test
    fun continueForEveryProfileLibrariesForActive() = runTest {
        val recording = RecordingLibrary()
        val retry = refreshPlexProfiles(recording.library, listOf(owner, first, second), active = first)
        assertEquals(listOf(owner, first, second), recording.continued)
        assertEquals(listOf(first), recording.librariesFor)
        assertFalse(retry)
    }

    @Test
    fun stopsAfterFirstUnreachable() = runTest {
        val recording = RecordingLibrary { _, fake -> fake.status.value = PlexStatus.Unreachable }
        val retry = refreshPlexProfiles(recording.library, listOf(owner, first, second), active = owner)
        assertEquals(listOf(owner), recording.continued)
        assertEquals(emptyList<ProfileId>(), recording.librariesFor)
        assertTrue(retry)
    }
}
