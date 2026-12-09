package com.garulf.overwatch.plex.play

import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shelf.LaunchRecorder
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class PlexHandoffTest {
    private val machine = "0123456789abcdef0123456789abcdef01234567"
    private val recorded = mutableListOf<Triple<String, String, Long>>()
    private val recorder = LaunchRecorder { profile, key, time -> recorded += Triple(profile, key, time) }
    private val started = mutableListOf<Pair<String, String>>()

    private fun handoff(machineId: String? = machine, accept: Boolean = true) = PlexHandoff(
        starter = { uri, pkg -> started += uri to pkg; accept },
        recorder = recorder,
        machineId = { machineId },
        clock = { Instant.ofEpochMilli(1234) },
    )

    @Test
    fun startedRecordsItemKeyOnly() = runTest {
        val result = handoff().open(plexItem(ratingKey = "7"), PlayOption.PLEX_APP, ProfileId("owner"))
        assertEquals(HandoffResult.Started, result)
        assertEquals(listOf(Triple("owner", "plex:7", 1234L)), recorded)
        assertEquals(
            listOf("plex://libraries/$machine/unmatched/%2Flibrary%2Fmetadata%2F7" to "com.plexapp.android"),
            started,
        )
    }

    @Test
    fun notInstalledWhenStarterFails() = runTest {
        val result = handoff(accept = false).open(plexItem(), PlayOption.RESUME, ProfileId("owner"))
        assertEquals(HandoffResult.NotInstalled, result)
        assertEquals(emptyList<Triple<String, String, Long>>(), recorded)
    }

    @Test
    fun missingMachineIdDoesNotStart() = runTest {
        val result = handoff(machineId = null).open(plexItem(), PlayOption.RESUME, ProfileId("owner"))
        assertEquals(HandoffResult.NotInstalled, result)
        assertEquals(emptyList<Pair<String, String>>(), started)
        assertEquals(emptyList<Triple<String, String, Long>>(), recorded)
    }

    @Test
    fun recorderFailureStillReportsStarted() = runTest {
        val failing = PlexHandoff({ _, _ -> true }, { _, _, _ -> throw IllegalStateException("db closed") }, { machine }, { Instant.EPOCH })
        assertEquals(HandoffResult.Started, failing.open(plexItem(), PlayOption.RESUME, ProfileId("owner")))
    }

    @Test
    fun defaultKeyIsTheShowForEpisodes() {
        assertEquals("plex:5", defaultKey(plexItem(ratingKey = "9", kind = com.garulf.overwatch.plex.PlexKind.EPISODE, grandparentRatingKey = "5")))
        assertEquals("plex:7", defaultKey(plexItem(ratingKey = "7")))
    }
}
