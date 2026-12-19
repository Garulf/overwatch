package com.garulf.overwatch.plex.play

import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shelf.LaunchRecorder
import java.time.Instant
import kotlinx.coroutines.test.runTest
import com.garulf.overwatch.plex.PlexAccount
import com.garulf.overwatch.plex.PlexServerConfig
import com.garulf.overwatch.settings.PlexSecrets
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    fun recentResumeRequestsTheSpecificEpisodeInsteadOfItsShow() = runTest {
        val episode = plexItem(ratingKey = "7", kind = PlexKind.EPISODE, grandparentRatingKey = "3")
        assertEquals(HandoffResult.Started, handoff().resumeFromHome(episode, ProfileId("viewer")))
        assertEquals(listOf("plex://play/?metadataKey=%2Flibrary%2Fmetadata%2F7&server=$machine" to PLEX_PACKAGE), started)
        assertEquals(listOf("plex:7", "plex:3"), recorded.map { it.second })
    }

    @Test
    fun episodeRecordsEpisodeAndShowKeys() = runTest {
        val episode = plexItem(ratingKey = "7", kind = PlexKind.EPISODE, grandparentRatingKey = "3")
        handoff().open(episode, PlayOption.PLEX_APP, ProfileId("owner"))
        assertEquals(
            listOf(Triple("owner", "plex:7", 1234L), Triple("owner", "plex:3", 1234L)),
            recorded,
        )
    }

    @Test
    fun builtInStartsTheExactEpisodeForTheViewerAndRecordsBothKeys() = runTest {
        val episode = plexItem(ratingKey = "17", kind = PlexKind.EPISODE, grandparentRatingKey = "3")
        val viewer = ProfileId("viewer")
        val handoff = PlexHandoff(
            starter = { _, _ -> error("Unexpected Plex app launch") },
            recorder = recorder,
            machineId = { machine },
            clock = { Instant.ofEpochMilli(1234) },
            builtIn = flowOf(true),
            startBuiltIn = { item, option, profile, machineId ->
                assertEquals(episode, item)
                assertEquals(PlayOption.FROM_START, option)
                assertEquals(viewer, profile)
                assertEquals(machine, machineId)
                true
            },
        )
        assertEquals(HandoffResult.Started, handoff.open(episode, PlayOption.FROM_START, viewer))
        assertEquals(listOf(Triple("viewer", "plex:17", 1234L), Triple("viewer", "plex:3", 1234L)), recorded)
        assertEquals(true, handoff.consumeStarted())
    }

    @Test
    fun failedBuiltInLaunchDoesNotOpenAnotherPlayerOrRecordAPlay() = runTest {
        val handoff = PlexHandoff(
            starter = { _, _ -> error("Unexpected Plex app launch") },
            recorder = recorder,
            machineId = { machine },
            clock = { Instant.EPOCH },
            builtIn = flowOf(true),
            startBuiltIn = { _, _, _, _ -> false },
        )
        assertEquals(HandoffResult.BuiltInUnavailable, handoff.open(plexItem(), PlayOption.RESUME, ProfileId("owner")))
        assertEquals(false, handoff.consumeStarted())
        assertEquals(0, recorded.size)
    }

    @Test
    fun startedHandoffIsConsumedOnce() = runTest {
        val handoff = handoff()
        assertEquals(false, handoff.consumeStarted())
        handoff.open(plexItem(), PlayOption.PLEX_APP, ProfileId("owner"))
        assertEquals(true, handoff.consumeStarted())
        assertEquals(false, handoff.consumeStarted())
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
        assertEquals(HandoffResult.NoServer, result)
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

    @Test
    fun machineIdMayBeReadFromASuspendingSource() = runTest {
        val slow = PlexHandoff({ _, _ -> true }, recorder, { delay(10); machine }, { Instant.EPOCH })
        assertEquals(HandoffResult.Started, slow.open(plexItem(), PlayOption.RESUME, ProfileId("owner")))
    }

    @Test
    fun currentMachineIdWaitsForAColdAccountFlow() = runTest {
        val account = PlexAccount(
            PlexServerConfig(machine, "Test Server", emptyList(), null),
            PlexSecrets("test-account-token", "test-server-token"),
        )
        assertEquals(machine, flow { delay(10); emit(account) }.currentMachineId())
        assertNull(flowOf<PlexAccount?>(null).currentMachineId())
    }
}
