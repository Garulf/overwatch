package com.garulf.overwatch.notify

import com.garulf.overwatch.apps.PackageEvent
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.gamestream.ServerInfo
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OwnEventSourcesTest {
    private val awake = HostState.Awake(ServerInfo("pc", "host-1", "7.1", 47984, null, true, null), paired = true)

    private fun change(previous: HostState, current: HostState) =
        hostTransitionEvent(previous, current, hostName = "Made-up PC", hostId = "host-1")

    @Test
    fun installedAppPostsAppInstalledWithLabel() = runTest {
        val events = packageNotices(flowOf(PackageEvent("com.example.game", updated = false))) { "Made-up Game" }.toList()

        assertEquals(
            listOf(OwnEvent(NoticeFamily.APPS, "com.example.game", "App installed", "Made-up Game", NoticeTarget.OpenApp("com.example.game"))),
            events,
        )
        assertEquals("apps:com.example.game", events.single().key)
    }

    @Test
    fun replacedAppPostsAppUpdated() = runTest {
        val events = packageNotices(flowOf(PackageEvent("com.example.game", updated = true))) { "Made-up Game" }.toList()

        assertEquals("App updated", events.single().title)
        assertEquals("Made-up Game", events.single().body)
    }

    @Test
    fun nonLaunchablePackagePostsNothing() = runTest {
        val events = packageNotices(flowOf(PackageEvent("com.example.service", updated = true))) { null }.toList()

        assertEquals(emptyList<OwnEvent>(), events)
    }

    @Test
    fun hostAsleepOrWakingToAwakePostsOnline() {
        val expected = OwnEvent(NoticeFamily.GAME_HOST, "host-1", "Made-up PC is online", "Ready to stream.", NoticeTarget.Games)

        assertEquals(expected, change(HostState.Asleep, awake))
        assertEquals(expected, change(HostState.Waking, awake))
    }

    @Test
    fun hostAwakeToAsleepPostsOffline() {
        val expected = OwnEvent(NoticeFamily.GAME_HOST, "host-1", "Made-up PC is offline", null, NoticeTarget.Games)

        assertEquals(expected, change(awake, HostState.Asleep))
    }

    @Test
    fun otherChangesPostNothing() {
        assertNull(change(HostState.Checking, awake))
        assertNull(change(HostState.Checking, HostState.Asleep))
        assertNull(change(HostState.NotSetUp, awake))
        assertNull(change(awake, HostState.Waking))
        assertNull(change(awake, HostState.Checking))
    }
}
