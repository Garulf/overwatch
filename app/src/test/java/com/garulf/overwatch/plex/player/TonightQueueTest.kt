package com.garulf.overwatch.plex.player

import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.profile.OWNER_PROFILE
import org.junit.Assert.*
import org.junit.Test

class TonightQueueTest {
    @Test
    fun explicitOrderIsUniqueAndScopedToOneViewer() {
        val viewer = PlexViewer(OWNER_PROFILE, "server", null, true)
        val other = viewer.copy(server = "other")
        val queue = TonightQueue()
        val a = plexItem("1").copy(durationMs = 1000)
        val b = plexItem("2").copy(durationMs = 3000, viewOffsetMs = 500)
        queue.add(viewer, a, false)
        queue.add(viewer, b, false)
        queue.add(viewer, b, true)
        assertEquals(listOf(b, a), queue.items(viewer))
        assertEquals(3500L, remainingQueueMs(queue.items(viewer)))
        queue.move(viewer, 1, -1)
        assertEquals(a, queue.items(viewer).first())
        queue.remove(viewer, a.ratingKey)
        assertEquals(listOf(b), queue.items(viewer))
        assertTrue(queue.items(other).isEmpty())
        queue.add(other, a, false)
        assertTrue(queue.items(viewer).isEmpty())
        queue.clear()
        assertTrue(queue.items(other).isEmpty())
    }
}
