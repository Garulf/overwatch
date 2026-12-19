package com.garulf.overwatch.sync

import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerPerson
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.sync.data.Field
import com.garulf.overwatch.sync.data.PIN
import com.garulf.overwatch.sync.data.SCHEMA
import com.garulf.overwatch.sync.data.SyncChoice
import com.garulf.overwatch.sync.data.Version
import com.garulf.overwatch.sync.data.conflict
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class PeerProtocolTest {
    private val owner = PickerPerson(OWNER_SEED)
    private fun household(id: String, managed: Boolean = false) = Directory(
        listOf(owner, owner.copy(id = id, name = "Person")), if (managed) setOf(id) else emptySet(), emptyList(), "",
    )
    private val plan = Plan(links = mapOf("here" to "there"))
    private val agreement = Agreement("pair", plan)

    @Test fun onlyOneToOneMatchesBetweenEquivalentUsers() {
        val local = household("here")
        val other = household("there")
        assertTrue(plan.valid(local, other))
        assertTrue(plan.reversed().valid(other, local))
        assertTrue(plan.valid(local, household("there", true)))
        assertFalse(Plan(links = mapOf("owner" to "there")).valid(local, other))
        assertFalse(Plan(links = mapOf("here" to "there", "owner" to "there")).valid(local, other))
        assertFalse(Plan(links = mapOf("here" to "missing")).valid(local, other))
    }

    @Test fun approvalIsBoundToBothPreviewsAndToTheManagedUserMapping() {
        val here = household("here", true)
        val there = household("there", true)
        val match = plan.reviewed(here, there)
        assertTrue(match.canApprove(here, there))
        assertTrue(match.reversed().canApprove(there, here))
        assertTrue(plan.reviewed(here, household("there")).canApprove(here, household("there")))
        assertFalse(match.canApprove(here, household("there")))
        assertFalse(match.canApprove(here.copy(accounts = listOf("Other sign-in")), there))
        assertFalse(match.canApprove(here, there.copy(people = there.people.map { it.copy(locked = true) })))
        assertFalse(plan.canApprove(here, there))
    }

    @Test fun onlyTheCodeHostCanSetTheLimitsAndInitialPreferenceForSetup() {
        val joiner = household("here")
        val host = household("there")
        val proposed = plan.copy(preferHere = false).reviewed(joiner, host)
        assertTrue(proposed.canApprove(joiner, host))
        assertTrue(SetupScope().allows(proposed))
        assertTrue(proposed.reversed().preferHere)
        assertFalse(SetupScope().allows(proposed.copy(preferHere = true)))
        assertFalse(SetupScope(settings = false).allows(proposed))
        assertTrue(SetupScope(settings = false).allows(proposed.copy(settings = false)))
        assertFalse(SetupScope(profiles = false).allows(proposed))
        val settings = proposed.copy(links = emptyMap(), playback = false)
        assertTrue(SetupScope(profiles = false).allows(settings))
        assertFalse(SetupScope(profiles = false).allows(settings.copy(playback = true)))
        assertFalse(SetupScope(profiles = false, settings = false).allows(settings))
    }

    @Test fun reviewListsOnlyAccountsIncludedByTheSelectedProfilesAndSettings() {
        val user = "YouTube · Person · Personal"
        val global = "Plex · Library"
        val directory = household("here").copy(accounts = listOf(user, global))
        assertEquals(listOf(global), directory.sharedAccounts(emptySet(), settings = true))
        assertEquals(listOf(user), directory.sharedAccounts(setOf("here"), settings = false))
        assertTrue(directory.sharedAccounts(setOf(owner.id), settings = false).isEmpty())
    }

    @Test fun setupIsExplicitOnTheWireAndOrdinaryProposalsStillRequireApproval() {
        val regular = Json.encodeToString(Packet(Kind.PROPOSE, plan.id))
        assertFalse(regular.contains("setup"))
        assertNull(Json.decodeFromString<Packet>(regular).setup)
        for (scope in listOf(SetupScope(), SetupScope(settings = false), SetupScope(profiles = false))) {
            val encoded = Json.encodeToString(Packet(Kind.PROPOSE, plan.id, setup = scope))
            assertEquals(scope, Json.decodeFromString<Packet>(encoded).setup)
        }
    }

    @Test fun addedPersonGetsNewLocalIdentityAndCannotReplaceSomeone() {
        val add = Plan(links = mapOf("p12345678" to "there"), addHere = setOf("p12345678"))
        val empty = Directory(listOf(owner), emptySet(), emptyList(), "")
        assertTrue(add.valid(empty, household("there")))
        assertFalse(add.valid(household("here"), household("there")))
        assertTrue(add.valid(empty, household("there", true)))
    }

    @Test fun packetWithoutSchemaComesFromAnOutdatedPeer() {
        assertTrue(Json.decodeFromString<Packet>("{\"kind\":\"PULSE\"}").outdated())
        val current = Json.decodeFromString<Packet>(Json.encodeToString(Packet(Kind.PULSE, schema = SCHEMA)))
        assertEquals(SCHEMA, current.schema)
        assertFalse(current.outdated())
        assertTrue(Packet(Kind.PULSE).outdated())
        assertFalse(Packet(Kind.PULSE).stamped().outdated())
        assertTrue(Packet(Kind.DATA, schema = 2).outdated())
        assertTrue(Packet(Kind.DATA, schema = SCHEMA + 1).outdated())
    }

    @Test fun reviewPulseTellsTheOtherTvToPauseWithoutSendingFieldDetails() {
        val pulse = Packet(Kind.PULSE, plan.id, "there", reviewing = true).stamped()
        val message = Json.decodeFromString<Packet>(Json.encodeToString(pulse))
        assertTrue(message.reviewing)
        assertTrue(message.payload.isEmpty())
        assertNull(linkedViewer(agreement, message))
        assertFalse(Packet(Kind.PULSE, plan.id).stamped().reviewing)
    }

    @Test fun aChoiceExpiresWhenEitherThePairingPlanOrConnectionChanges() {
        val review = conflict("here", "Ashley", PIN, Field("one", Version.first("a")), Field("two", Version.first("b")))
        val choice = SyncChoice(review, keepHere = true)
        val ui = PairingUi(
            links = mapOf("tv" to agreement), reviews = mapOf("tv" to listOf(review)), live = setOf("tv"),
        )
        assertTrue(ui.canResolve("tv", agreement.route, choice))
        assertFalse(ui.canResolve("tv", agreement.copy(pairing = "new").route, choice))
        assertFalse(ui.canResolve("tv", agreement.copy(plan = plan.copy(id = "new")).route, choice))
        assertFalse(ui.copy(live = emptySet()).canResolve("tv", agreement.route, choice))
        assertFalse(ui.copy(pending = mapOf("tv" to choice)).canResolve("tv", agreement.route, choice))
        assertFalse(ui.copy(reviews = emptyMap()).canResolve("tv", agreement.route, choice))

        val connection = Any()
        val pending = ui.copy(pending = mapOf("tv" to choice))
        fun checkCommit(state: PairingUi, enabled: Boolean = true, current: Any? = connection) =
            state.requireCurrent("tv", agreement.route, choice, enabled, connection, current)
        checkCommit(pending)
        assertThrows(ExpiredSync::class.java) { checkCommit(pending, enabled = false) }
        assertThrows(ExpiredSync::class.java) { checkCommit(pending, current = Any()) }
        assertThrows(ExpiredSync::class.java) { checkCommit(pending.copy(live = emptySet())) }
        assertThrows(ExpiredSync::class.java) { checkCommit(pending.copy(reviews = emptyMap())) }
        assertThrows(ExpiredSync::class.java) { checkCommit(pending.copy(links = emptyMap())) }
        assertThrows(ExpiredSync::class.java) { checkCommit(ui) }
    }

    @Test fun aForcedReplyDoesNotStartARetryLoop() {
        val memory = SyncMemory()
        assertTrue(memory.markSent("tv", "one"))
        memory.resend("tv")
        assertFalse(memory.isSent("tv", "one"))
        assertFalse(memory.markSent("tv", "one"))
        assertTrue(memory.isSent("tv", "one"))
        memory.resend("tv")
        assertTrue(memory.markSent("tv", "two"))
        memory.forget("tv")
        assertFalse(memory.isSent("tv", "two"))
    }

    @Test fun olderPlansAndDirectoriesStillDecode() {
        val old = Json.decodeFromString<Plan>("{\"id\":\"${plan.id}\",\"links\":{\"here\":\"there\"},\"addHere\":[]}")
        assertTrue(old.addThere.isEmpty() && old.removeHere.isEmpty() && old.skipThere.isEmpty() && !old.automatic)
        val encoded = Json.encodeToString(household("here"))
        assertFalse(encoded.contains("tombstones"))
        assertEquals(household("here"), Json.decodeFromString<Directory>(encoded))
    }

    @Test fun unknownRelinkedOrConflictedViewerCannotReceivePlayback() {
        val pulse = Packet(Kind.PULSE, plan.id, "there")
        assertEquals("here", linkedViewer(agreement, pulse))
        assertNull(linkedViewer(agreement, Packet(Kind.PULSE, "old", "there")))
        assertNull(linkedViewer(agreement, Packet(Kind.PULSE, plan.id, "owner")))
        assertNull(linkedViewer(agreement.copy(conflicts = listOf("PIN")), pulse))
    }

    @Test fun presenceWorksWithoutPlaybackAndExpiresForSilentOrDisconnectedTvs() {
        val names = mapOf("a" to "Den", "b" to "Kitchen")
        val pulses = mapOf("a" to Presence("here", 0L, false), "b" to Presence("here", 1L, true))
        assertEquals(listOf("Den", "Kitchen"), roomsFor(names, pulses, 1).getValue(ProfileId("here")))
        assertEquals(listOf("Kitchen"), roomsFor(names, pulses, PRESENCE_TTL_MS).getValue(ProfileId("here")))
        assertTrue(roomsFor(emptyMap(), pulses, 1).isEmpty())
        assertTrue(roomsFor(names, pulses, PRESENCE_TTL_MS + 1).isEmpty())
    }

    @Test fun offersGoToEveryConnectedPeerLinkedForTheViewerWithoutPresence() {
        val linked = Agreement("pair", Plan(links = mapOf("here" to "there")), initial = false)
        val names = mapOf("a" to "Den", "b" to "Kitchen")
        assertEquals(mapOf("a" to "Den"), mediaPeers("here", mapOf("a" to linked), names, enabled = true))
        assertTrue(mediaPeers("here", mapOf("a" to linked), names, enabled = false).isEmpty())
        assertTrue(mediaPeers("other", mapOf("a" to linked), names, true).isEmpty())
        assertTrue(mediaPeers("here", mapOf("a" to linked.copy(conflicts = listOf("PIN"))), names, true).isEmpty())
        assertTrue(mediaPeers(null, mapOf("a" to linked), names, true).isEmpty())
        assertTrue(mediaPeers("here", mapOf("a" to linked.copy(initial = true)), names, true).isEmpty())
        assertTrue(mediaPeers("here", mapOf("c" to linked), names, true).isEmpty())
    }

    @Test fun savedLinksFromBeforeTheManagedFieldWasRemovedStillLoad() {
        val raw = "{\"links\":{\"peer\":{\"pairing\":\"pair\",\"plan\":{\"id\":\"plan\"," +
            "\"links\":{\"here\":\"there\"},\"managed\":[\"here\"]}}},\"approvals\":{}}"
        val book = decodeLinkBook(raw)
        assertEquals(mapOf("here" to "there"), book.links.getValue("peer").plan.links)
    }

    @Test fun incomingOffersRouteByWhoIsOnScreen() {
        assertEquals(MediaRoute.LIVE, mediaRoute("here", "here", foreground = true, separate = false))
        assertEquals(MediaRoute.PARK, mediaRoute("here", "someone", foreground = true, separate = false))
        assertEquals(MediaRoute.PARK, mediaRoute("here", null, foreground = true, separate = false))
        assertEquals(MediaRoute.HOLD_FOR_USER, mediaRoute("here", null, foreground = true, separate = true))
        assertEquals(MediaRoute.HOLD_FOR_USER, mediaRoute("here", null, foreground = false, separate = true, bridgeViewer = "someone"))
        assertEquals(MediaRoute.DROP, mediaRoute("here", null, foreground = false, separate = true, bridgeViewer = "here"))
        assertEquals(MediaRoute.PARK, mediaRoute("here", "here", foreground = false, separate = false))
    }

    @Test fun unchangedPagesStayQuietUntilThePeerRequestsARetry() {
        val memory = SyncMemory()
        memory.markSent("tv", "first", 0)
        memory.markSent("tv", "second", 100)
        memory.markSent("other", "first", 0)
        assertTrue(memory.isSent("tv", "first", 0))
        assertTrue(memory.isSent("tv", "second", 100))
        assertFalse(memory.isSent("tv", "changed", 100))
        memory.resend("tv")
        assertTrue(memory.isSent("other", "first", 0))
        assertFalse(memory.isSent("tv", "first", 0))
        assertFalse(memory.isSent("tv", "second", 100))
        assertFalse(memory.markSent("tv", "first", 0))
        assertTrue(memory.isSent("tv", "first", 0))
        assertFalse(memory.isSent("tv", "second", 100))
        assertFalse(memory.markSent("tv", "second", 100))
        assertTrue(memory.isSent("tv", "second", 100))
        memory.resend("tv")
        assertTrue(memory.markSent("tv", "changed", 100))
        assertFalse(memory.isSent("tv", "first", 0))
    }

    @Test fun turningSyncBackOnForgetsWhatWasSentWhileItWasOff() {
        val memory = SyncMemory()
        assertTrue(memory.switch(true))
        memory.markSent("tv", "a")
        memory.markReceived("tv", "b")
        assertTrue(memory.isSent("tv", "a") && memory.isReceived("tv", "b"))
        assertFalse(memory.switch(true))
        assertTrue(memory.isSent("tv", "a"))
        assertFalse(memory.switch(false))
        assertFalse(memory.switch(false))
        assertTrue(memory.switch(true))
        assertFalse(memory.isSent("tv", "a"))
        assertFalse(memory.isReceived("tv", "b"))
    }

    @Test fun onlyPeopleWithACopyOnBothTvsMeetForTheFirstTime() {
        val before = Plan(links = mapOf("owner" to "owner", "a1" to "b1", "a5" to "b5"))
        val after = Plan(
            links = mapOf(
                "owner" to "owner", "a1" to "b1", "a2" to "b2", "p00000001" to "b3", "a4" to "p00000002", "a5" to "b6",
            ),
            addHere = setOf("p00000001"), addThere = setOf("p00000002"),
        )
        assertEquals(setOf("a2", "a5"), newlyMet(before, after))
    }
}
