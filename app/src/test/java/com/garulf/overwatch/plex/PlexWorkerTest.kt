package com.garulf.overwatch.plex

import com.garulf.overwatch.plex.ui.FakePlexLibrary
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class PlexWorkerTest {
    private val owner = ProfileId("owner")
    private val first = ProfileId("p00000001")
    private val second = ProfileId("p00000002")

    private class RecordingLibrary(
        private val notLinked: Set<ProfileId> = emptySet(),
        private val onContinue: (ProfileId, FakePlexLibrary) -> Unit = { _, _ -> },
    ) {
        val fake = FakePlexLibrary()
        val continued = mutableListOf<ProfileId>()
        val librariesFor = mutableListOf<ProfileId>()

        val library = object : PlexLibrary by fake {
            override fun status(profile: ProfileId) =
                kotlinx.coroutines.flow.flowOf(if (profile in notLinked) PlexStatus.NotLinked else fake.status.value)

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
        val refresh = refreshPlexProfiles(recording.library, listOf(owner, first, second), active = first) { false }
        assertEquals(listOf(owner, first, second), recording.continued)
        assertEquals(listOf(first), recording.librariesFor)
        assertEquals(PlexRefresh.DONE, refresh)
    }

    @Test
    fun stopsAfterFirstUnreachable() = runTest {
        val recording = RecordingLibrary(onContinue = { _, fake -> fake.status.value = PlexStatus.Unreachable })
        val refresh = refreshPlexProfiles(recording.library, listOf(owner, first, second), active = owner) { false }
        assertEquals(listOf(owner), recording.continued)
        assertEquals(emptyList<ProfileId>(), recording.librariesFor)
        assertEquals(PlexRefresh.UNREACHABLE, refresh)
    }

    @Test
    fun skipsProfilesThatAreNotLinkedSoStaleUnreachableDoesNotStopTheRun() = runTest {
        val recording = RecordingLibrary(notLinked = setOf(first), onContinue = { _, fake -> fake.status.value = PlexStatus.Ready })
        recording.fake.status.value = PlexStatus.Unreachable
        val refresh = refreshPlexProfiles(recording.library, listOf(first, second), active = second) { false }
        assertEquals(listOf(second), recording.continued)
        assertEquals(listOf(second), recording.librariesFor)
        assertEquals(PlexRefresh.DONE, refresh)
    }

    @Test
    fun leavesPlexAloneWhileAPlayerIsOpen() = runTest {
        val recording = RecordingLibrary()
        val refresh = refreshPlexProfiles(recording.library, listOf(owner, first), active = owner) { true }
        assertEquals(emptyList<ProfileId>(), recording.continued)
        assertEquals(emptyList<ProfileId>(), recording.librariesFor)
        assertEquals(PlexRefresh.POSTPONED, refresh)
    }

    @Test
    fun stopsWhenAPlayerOpensDuringTheRun() = runTest {
        var open = false
        val recording = RecordingLibrary(onContinue = { profile, _ -> open = profile == first })
        val refresh = refreshPlexProfiles(recording.library, listOf(owner, first, second), active = owner) { open }
        assertEquals(listOf(owner, first), recording.continued)
        assertEquals(emptyList<ProfileId>(), recording.librariesFor)
        assertEquals(PlexRefresh.POSTPONED, refresh)
    }
}
