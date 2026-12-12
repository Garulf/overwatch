package com.garulf.overwatch.notify

import com.garulf.overwatch.apps.PackageEvent
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.gamestream.ServerInfo
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class OwnEventSourcesTest {
    private val awake = HostState.Awake(ServerInfo("pc", "host-1", "7.1", 47984, null, true, null), paired = true)

    private suspend fun hostEvents(vararg states: HostState) =
        hostNotices(flowOf(*states), hostName = { "Made-up PC" }, hostId = { "host-1" }).toList()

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
    fun hostAsleepToAwakePostsOnline() = runTest {
        val expected = OwnEvent(NoticeFamily.GAME_HOST, "host-1", "Made-up PC is online", "Ready to stream.", NoticeTarget.Games)

        assertEquals(listOf(expected), hostEvents(HostState.Asleep, awake))
        assertEquals(listOf(expected), hostEvents(HostState.Asleep, HostState.Waking, awake))
    }

    @Test
    fun hostAwakeToAsleepPostsOffline() = runTest {
        val expected = OwnEvent(NoticeFamily.GAME_HOST, "host-1", "Made-up PC is offline", null, NoticeTarget.Games)

        assertEquals(listOf(expected), hostEvents(awake, HostState.Asleep))
        assertEquals(listOf(expected), hostEvents(awake, HostState.Checking, HostState.Asleep))
    }

    @Test
    fun firstStateAndCheckingPostNothing() = runTest {
        assertEquals(emptyList<OwnEvent>(), hostEvents(awake))
        assertEquals(emptyList<OwnEvent>(), hostEvents(HostState.Checking, awake))
        assertEquals(emptyList<OwnEvent>(), hostEvents(HostState.Asleep, HostState.Checking, HostState.Asleep))
        assertEquals(emptyList<OwnEvent>(), hostEvents(HostState.Asleep, HostState.NotSetUp, awake))
        assertEquals(emptyList<OwnEvent>(), hostEvents(awake, HostState.Waking))
    }
}
