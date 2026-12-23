package com.garulf.overwatch.update

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenPlayersTest {
    private var closedCalls = 0
    private var openedCalls = 0
    private val players = OpenPlayers(onFirstOpened = { openedCalls++ }, onAllClosed = { closedCalls++ })

    private fun player(): LifecycleRegistry {
        val owner = object : LifecycleOwner {
            val registry = LifecycleRegistry.createUnsafe(this)
            override val lifecycle: Lifecycle get() = registry
        }
        return owner.registry.also { it.addObserver(players) }
    }

    @Test
    fun aStartedPlayerCountsAsOpen() {
        val plex = player()
        plex.currentState = Lifecycle.State.CREATED
        assertFalse(players.any)

        plex.currentState = Lifecycle.State.RESUMED
        assertTrue(players.any)
        assertEquals(1, openedCalls)

        plex.currentState = Lifecycle.State.DESTROYED
        assertFalse(players.any)
        assertEquals(1, closedCalls)
    }

    @Test
    fun staysOpenUntilTheLastPlayerStops() {
        val plex = player()
        val stream = player()
        assertEquals(0, players.count.value)
        plex.currentState = Lifecycle.State.STARTED
        stream.currentState = Lifecycle.State.STARTED
        assertEquals(2, players.count.value)
        assertEquals(1, openedCalls)

        plex.currentState = Lifecycle.State.CREATED
        assertEquals(1, players.count.value)
        assertTrue(players.any)
        assertEquals(0, closedCalls)

        stream.currentState = Lifecycle.State.CREATED
        assertEquals(0, players.count.value)
        assertFalse(players.any)
        assertEquals(1, closedCalls)
    }
}
