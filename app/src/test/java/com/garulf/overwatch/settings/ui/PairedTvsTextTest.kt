package com.garulf.overwatch.settings.ui

import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerPerson
import com.garulf.overwatch.sync.Directory
import com.garulf.overwatch.sync.Plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PairedTvsTextTest {
    private fun person(id: String, name: String) = PickerPerson(id, name, AvatarArt.ORBIT, AccentColor.BLUE, false)

    private fun dir(vararg people: PickerPerson, managed: Set<String> = emptySet()) =
        Directory(listOf(PickerPerson(OWNER_SEED)) + people, managed, emptyList(), "")

    @Test
    fun outdatedPeerNote() =
        assertEquals(listOf("Update Overwatch on Den to keep syncing"), syncNotes("Den", null, null, null, outdated = true))

    @Test
    fun leftOutAndKeptPeopleAreListed() {
        val local = Directory(listOf(PickerPerson(OWNER_SEED), PickerPerson(OWNER_SEED).copy(id = "a1", name = "Ashley")), setOf("a1"), emptyList(), "")
        val plan = Plan(links = mapOf("owner" to "owner"), skipHere = setOf("a1"))
        assertEquals(listOf("Ashley was removed on Den. Delete their separate app data here to remove them too."),
            syncNotes("Den", plan, local, Directory(listOf(PickerPerson(OWNER_SEED)), emptySet(), emptyList(), ""), false))
    }

    @Test
    fun notesListOutdatedThenLeftOutThenKeptPeople() {
        val local = dir(person("a1", "A"), person("a2", "B"), person("a3", "C"), person("a4", "D"), person("a5", "Ashley"))
        val remote = dir(person("b1", "E"), person("b2", "F"), person("b3", "G"), person("b4", "H"), person("b5", "I"))
        val plan = Plan(
            links = mapOf("owner" to "owner", "a1" to "b1", "a2" to "b2", "a3" to "b3", "a4" to "b4"),
            skipHere = setOf("a5"),
        )
        assertEquals(
            listOf(
                "Update Overwatch on Den to keep syncing",
                "I isn't synced: 6 people max",
                "Ashley was removed on Den. Delete their separate app data here to remove them too.",
            ),
            syncNotes("Den", plan, local, remote, outdated = true),
        )
    }

    @Test
    fun fullySyncedPeerHasNoNotes() {
        val plan = Plan(links = mapOf("owner" to "owner", "a1" to "b1"))
        assertTrue(syncNotes("Den", plan, dir(person("a1", "Mia")), dir(person("b1", "Mia")), false).isEmpty())
        assertTrue(syncNotes("Den", null, null, null, false).isEmpty())
    }

    @Test
    fun peerRowOffersOnlyTheStepThatApplies() {
        fun step(
            connected: Boolean = true,
            directories: Boolean = true,
            linked: Boolean = false,
            setup: Boolean = false,
            invited: Boolean = false,
            pending: Boolean = false,
        ) = peerStep(connected, directories, linked, setup, invited, pending)
        assertEquals(PeerStep.NONE, step(connected = false))
        assertEquals(PeerStep.OPEN_THERE, step(directories = false))
        assertEquals(PeerStep.NONE, step(directories = false, linked = true))
        assertEquals(PeerStep.REVIEW, step(invited = true))
        assertEquals(PeerStep.NONE, step(linked = true))
        assertEquals(PeerStep.NONE, step(linked = true, pending = true))
        assertEquals(PeerStep.STARTING, step(setup = true))
        assertEquals(PeerStep.STARTING, step(setup = true, pending = true))
        assertEquals(PeerStep.WAITING, step(pending = true))
        assertEquals(PeerStep.START, step())
    }
}
