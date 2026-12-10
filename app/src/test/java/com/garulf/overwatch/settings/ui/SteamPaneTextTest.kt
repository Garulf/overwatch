package com.garulf.overwatch.settings.ui

import com.garulf.overwatch.steam.SteamApiKey
import com.garulf.overwatch.steam.SteamStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SteamPaneTextTest {
    private val id = "76561198000000001"
    private val key = "00000000000000000000000000000000"

    @Test
    fun subtitleNeedsBothKeyAndId() {
        assertEquals("Not set up", steamSubtitle(SteamStatus.NotSetUp, false, null))
        assertEquals("Not set up", steamSubtitle(SteamStatus.Ready, true, null))
        assertEquals("Not set up", steamSubtitle(SteamStatus.Ready, false, id))
        assertEquals("Not set up", steamSubtitle(SteamStatus.Loading, false, null))
    }

    @Test
    fun subtitleFollowsStatus() {
        assertEquals("Connected · SteamID $id", steamSubtitle(SteamStatus.Ready, true, id))
        assertEquals("Key rejected by Steam", steamSubtitle(SteamStatus.KeyRejected, true, id))
        assertEquals("Game details are private", steamSubtitle(SteamStatus.Private, true, id))
        assertEquals("Steam unreachable", steamSubtitle(SteamStatus.Unreachable, true, id))
        assertEquals("Checking Steam...", steamSubtitle(SteamStatus.Loading, true, id))
    }

    @Test
    fun saveKeyRejectsShort() = runTest {
        val stored = mutableListOf<SteamApiKey>()
        var refreshes = 0
        val result = saveSteamKey("ABC123", TestScope(StandardTestDispatcher(testScheduler)), { stored += it }, { refreshes++ })
        advanceUntilIdle()
        assertEquals("A Steam Web API key is 32 letters and numbers.", result)
        assertTrue(stored.isEmpty())
        assertEquals(0, refreshes)
    }

    @Test
    fun saveKeyStoresUppercaseAndRefreshes() = runTest {
        val stored = mutableListOf<SteamApiKey>()
        var refreshes = 0
        val result = saveSteamKey(" ${key.replace('0', 'a')} ", TestScope(StandardTestDispatcher(testScheduler)), { stored += it }, { refreshes++ })
        advanceUntilIdle()
        assertNull(result)
        assertEquals(listOf(SteamApiKey("A".repeat(32))), stored)
        assertEquals(1, refreshes)
    }

    @Test
    fun saveSteamIdRejectsPrefix() = runTest {
        val stored = mutableListOf<String>()
        var refreshes = 0
        val result = saveSteamId("76561100000000001", TestScope(StandardTestDispatcher(testScheduler)), { stored += it }, { refreshes++ })
        advanceUntilIdle()
        assertEquals("A SteamID64 is 17 digits starting with 7656119.", result)
        assertTrue(stored.isEmpty())
        assertEquals(0, refreshes)
    }

    @Test
    fun saveSteamIdStoresAndRefreshes() = runTest {
        val stored = mutableListOf<String>()
        var refreshes = 0
        val result = saveSteamId(" $id ", TestScope(StandardTestDispatcher(testScheduler)), { stored += it }, { refreshes++ })
        advanceUntilIdle()
        assertNull(result)
        assertEquals(listOf(id), stored)
        assertEquals(1, refreshes)
    }

    @Test
    fun aFailingStoreDoesNotEscapeTheScope() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        var refreshes = 0
        val result = saveSteamId(id, scope, { error("disk full") }, { refreshes++ })
        advanceUntilIdle()
        assertNull(result)
        assertEquals(0, refreshes)
    }
}
