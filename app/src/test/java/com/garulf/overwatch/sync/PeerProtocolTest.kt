package com.garulf.overwatch.sync

import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerPerson
import com.garulf.overwatch.profile.ProfileId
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
        assertFalse(plan.valid(local, household("there", true)))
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
        assertFalse(match.canApprove(here.copy(accounts = listOf("Other sign-in")), there))
        assertFalse(match.canApprove(here, there.copy(people = there.people.map { it.copy(locked = true) })))
        assertFalse(match.stillMatches(emptySet()))
        assertTrue(match.stillMatches(setOf("here", "extra")))
        assertFalse(plan.canApprove(here, there))
    }

    @Test fun addedPersonGetsNewLocalIdentityAndCannotReplaceSomeone() {
        val add = Plan(links = mapOf("p12345678" to "there"), addHere = setOf("p12345678"))
        val empty = Directory(listOf(owner), emptySet(), emptyList(), "")
        assertTrue(add.valid(empty, household("there")))
        assertFalse(add.valid(household("here"), household("there")))
        assertFalse(add.valid(empty, household("there", true)))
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
}
