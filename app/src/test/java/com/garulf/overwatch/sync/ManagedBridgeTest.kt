package com.garulf.overwatch.sync

import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.MainSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.update.UpdatePrefs
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ManagedBridgeTest {
    private val names = mapOf("peer" to "Den")
    private val routes = mapOf("peer" to "pair/plan")
    private val frame = Routed("peer", Kind.PERSONAL, "data", "pair/plan")
    private val media = Routed("peer", Kind.MEDIA, "session", "pair/plan")
    private val connected = ManagedView(enabled = true, peers = names, playback = names, routes = routes)

    @Test fun personalFramesNeverCrossUsersOrSurviveATimeout() {
        var elapsed = 0L
        val bridge = ManagedBridge { elapsed }
        bridge.poll("a", true)
        bridge.publish("a", mapOf(ProfileId("b") to listOf("Den")), names, emptyMap(), routes)
        bridge.offer("a", frame)
        val b = bridge.poll("b", true)
        assertTrue(b.incoming.isEmpty())
        assertTrue(b.peers.isEmpty())
        assertTrue(b.routes.isEmpty())
        assertEquals(listOf("Den"), b.rooms["b"])
        bridge.publish("b", emptyMap(), names, emptyMap(), routes)
        bridge.offer("a", frame)
        assertTrue(bridge.poll("b", true).incoming.isEmpty())
        bridge.offer("b", frame)
        assertEquals(listOf(frame), bridge.poll("b", true).incoming)
        bridge.offer("b", frame)
        elapsed += 6_000
        assertNull(bridge.current())
        assertTrue(bridge.poll("b", true).incoming.isEmpty())
        bridge.poll("b", false)
        assertNull(bridge.current())
    }

    @Test fun parkedOfferReachesThePersonWhenTheyArriveWithoutPresence() {
        val bridge = ManagedBridge { 0L }
        bridge.park("a", media)
        bridge.poll("a", true)
        bridge.publish("a", emptyMap(), names, names, routes)
        assertEquals(listOf(media), bridge.poll("a", true).incoming)
        assertTrue(bridge.poll("a", true).incoming.isEmpty())
    }

    @Test fun parkedOfferWaitsForItsPersonAndDropsWithAStaleRouteOrPeer() {
        val bridge = ManagedBridge { 0L }
        val newer = Routed("peer", Kind.MEDIA, "newer", "pair/plan")
        bridge.park("a", media)
        bridge.park("a", newer)
        bridge.poll("b", true)
        bridge.publish("b", emptyMap(), names, names, routes)
        assertTrue(bridge.poll("b", true).incoming.isEmpty())
        bridge.poll("a", true)
        bridge.publish("a", emptyMap(), names, names, routes)
        assertEquals(listOf(newer), bridge.poll("a", true).incoming)

        bridge.park("a", media)
        bridge.publish("a", emptyMap(), names, names, mapOf("peer" to "pair/replanned"))
        bridge.publish("a", emptyMap(), names, names, routes)
        assertTrue(bridge.poll("a", true).incoming.isEmpty())

        bridge.park("a", media)
        bridge.drop("peer")
        bridge.publish("a", emptyMap(), names, names, routes)
        assertTrue(bridge.poll("a", true).incoming.isEmpty())
    }

    @Test fun pollWithoutPersonalDecodesFromTheOldShape() =
        assertNull(Json.decodeFromString<ManagedPoll>("{\"ready\":true,\"outgoing\":[]}").personal)

    @Test fun viewWithoutHeldOrHouseDecodesFromTheOldShape() {
        val view = Json.decodeFromString<ManagedView>("{\"enabled\":true}")
        assertNull(view.held)
        assertNull(view.settings)
        assertNull(view.player)
        assertFalse(view.liveTv)
    }

    private val main = MainSettings(
        LauncherSettings(
            null, TemperatureUnit.CELSIUS, lowEffects = true, builtInPlexPlayer = true,
            display = DisplaySettings(interfaceStyle = InterfaceStyle.NEXT, featuredRow = true),
        ),
        tvSyncEnabled = false,
    )

    private fun withHouseSize(size: Int) = main.copy(house = requireNotNull(main.house).copy(gameHostAddress = "x".repeat(size)))

    @Test fun thePickerGetsTheMainDisplayWhileHouseSettingsWaitForUnlock() {
        val player = PlaybackSettings(advertise = true, intros = true, credits = false)
        val locked = ManagedView().withMainSettings(main, false, UpdatePrefs(), player)
        assertEquals(main.copy(house = null), locked.settings)
        assertNull(locked.player)
        assertNull(locked.updates)

        val ready = ManagedView().withMainSettings(main, true, UpdatePrefs(), player)
        val received = Json.decodeFromString<ManagedView>(ready.fitted().second)
        assertFalse(received.enabled)
        assertEquals(main, received.settings)
        assertEquals(player, received.player)
        assertEquals(UpdatePrefs(), received.updates)
        assertTrue(received.routes.isEmpty())
    }

    @Test fun theMainDisplayAndPlexChoiceSurviveTrimmingAnOversizedReply() {
        val view = connected.copy(held = "h".repeat(200_000), settings = withHouseSize(200_000))
        val (sent, text) = view.fitted()
        assertNull(sent.held)
        assertEquals(main.copy(house = null), sent.settings)
        assertTrue(text.length <= BINDER_LIMIT)
    }

    @Test fun aReplanKeepsBookmarksAndOnlyANewPairingForgetsThem() {
        assertFalse(pairingChanged(null, "pair/plan"))
        assertFalse(pairingChanged("pair/plan", "pair/replanned"))
        assertTrue(pairingChanged("pair/plan", "repaired/plan"))
    }

    @Test fun changedRouteRejectsQueuedAndLateFramesEvenForTheSamePeer() {
        val bridge = ManagedBridge { 0L }
        bridge.poll("a", true)
        bridge.publish("a", emptyMap(), names, names, routes)
        bridge.offer("a", frame)
        bridge.offer("a", media)
        val next = Routed("peer", Kind.PERSONAL, "current", "pair/next")
        bridge.publish("a", emptyMap(), names, names, mapOf("peer" to next.route))
        bridge.offer("a", frame)
        bridge.offer("a", media)
        bridge.offer("a", next)
        assertEquals(listOf(next), bridge.poll("a", true).incoming)
        bridge.offer("a", next)
        bridge.drop("peer")
        val result = bridge.poll("a", true)
        assertTrue(result.incoming.isEmpty())
        assertFalse(result.accepts(next))
        assertTrue(result.routes.isEmpty())
    }

    @Test fun lockAndRevokedPlaybackDropPendingMessages() {
        val bridge = ManagedBridge { 0L }
        bridge.poll("a", true)
        bridge.publish("a", emptyMap(), names, names, routes)
        bridge.offer("a", media)
        bridge.publish("a", emptyMap(), names, emptyMap(), routes)
        bridge.offer("a", media)
        assertTrue(bridge.poll("a", true).incoming.isEmpty())
        bridge.offer("a", frame)
        assertTrue(bridge.poll("a", false).incoming.isEmpty())
        bridge.publish("a", emptyMap(), names, names, routes)
        bridge.offer("a", frame)
        val unlocked = bridge.poll("a", true)
        assertTrue(unlocked.routes.isEmpty())
        assertTrue(unlocked.incoming.isEmpty())
    }

    @Test fun onlyPermittedMappedKindsCanUseTheBridge() {
        assertTrue(connected.accepts(media))
        assertTrue(connected.accepts(frame))
        assertFalse(connected.accepts(Routed("peer", Kind.DATA, "data", frame.route)))
        assertFalse(connected.accepts(Routed("peer", Kind.PERSONAL, "x".repeat(180_001), frame.route)))
        assertFalse(connected.copy(playback = emptyMap()).accepts(media))
        assertFalse(connected.copy(peers = emptyMap()).accepts(frame))
        assertFalse(connected.copy(routes = emptyMap()).accepts(frame))
    }

    @Test fun secondaryServiceStartsAndStopsOncePerTransition() {
        val changes = mutableListOf<Boolean>()
        val service = ManagedService { changes.add(it) }
        repeat(3) { service.update(true) }
        assertTrue(service.active)
        repeat(3) { service.update(false) }
        assertFalse(service.active)
        service.update(true)
        assertEquals(listOf(true, false, true), changes)
    }

    @Test fun secondaryDiscardsStaleGrantsAndMediaAndResendsAfterRelink() {
        val outbox = ManagedOutbox()
        outbox.update(connected)
        outbox.personal("peer", frame.route, "data", 1L)
        outbox.media("peer", "session")
        val replacement = "otherPair/plan"
        outbox.update(connected.copy(routes = mapOf("peer" to replacement)))
        outbox.personal("peer", frame.route, "late", 2L)
        assertTrue(outbox.next().isEmpty())
        outbox.personal("peer", replacement, "data", 3L)
        assertEquals(replacement, outbox.next().single().route)
    }

    @Test fun secondaryDisconnectDropsPendingDataAndResendsAfterReconnect() {
        val outbox = ManagedOutbox()
        outbox.update(connected)
        outbox.personal("peer", frame.route, "data", 1L)
        outbox.media("peer", "session")
        outbox.update(ManagedView())
        outbox.update(connected)
        assertTrue(outbox.next().isEmpty())
        outbox.personal("peer", frame.route, "data", 2L)
        assertEquals("data", outbox.next().single().raw)
    }

    @Test fun retryUnacknowledgedSnapshotPeriodicallyAndReplaceSupersededGrants() {
        val outbox = ManagedOutbox()
        outbox.update(connected)
        outbox.personal("peer", frame.route, "old", 0L)
        outbox.personal("peer", frame.route, "new", 1L)
        assertEquals("new", outbox.next().single().raw)
        outbox.personal("peer", frame.route, "new", HEARTBEAT_MS)
        assertTrue(outbox.next().isEmpty())
        outbox.personal("peer", frame.route, "new", 1L + 4 * HEARTBEAT_MS)
        assertEquals("new", outbox.next().single().raw)
        assertTrue(outbox.next().isEmpty())
    }

    @Test fun aReplyTooBigForOneBinderCallDefersHouseThenHeld() {
        val incoming = listOf(frame.copyRaw("r".repeat(60_000)))
        val (both, bothText) = connected.copy(incoming = incoming, held = "h".repeat(50_000), settings = withHouseSize(100_000)).fitted()
        assertNull(both.settings?.house)
        assertEquals(50_000, both.held?.length)
        assertTrue(bothText.length <= BINDER_LIMIT)
        val (big, bigText) = connected.copy(incoming = incoming, held = "h".repeat(150_000), settings = withHouseSize(10_000)).fitted()
        assertNull(big.held)
        assertEquals(10_000, big.settings?.house?.gameHostAddress?.length)
        assertEquals(incoming.single().raw, big.incoming.single().raw)
        assertTrue(bigText.length <= BINDER_LIMIT)
        val small = connected.copy(held = "h", settings = main)
        assertEquals(small, small.fitted().first)
    }

    @Test fun aRequestTooBigForOneBinderCallDefersThePersonalSnapshot() {
        val poll = ManagedPoll(true, listOf(frame.copyRaw("r".repeat(120_000))), null, "p".repeat(100_000))
        val (sent, text) = poll.fitted()
        assertNull(sent.personal)
        assertEquals(1, sent.outgoing.size)
        assertTrue(text.length <= BINDER_LIMIT)
        assertEquals("p", ManagedPoll(true, emptyList(), null, "p").fitted().first.personal)
    }

    private fun Routed.copyRaw(raw: String) = Routed(peer, kind, raw, route)
}
