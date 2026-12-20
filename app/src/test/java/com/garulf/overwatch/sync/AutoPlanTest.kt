package com.garulf.overwatch.sync

import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerPerson
import com.garulf.overwatch.profile.ProfileId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoPlanTest {
    private val owner = OWNER_SEED.id.value

    private fun person(id: String, name: String) = PickerPerson(id, name, AvatarArt.ORBIT, AccentColor.BLUE, false)

    private fun dir(vararg people: PickerPerson, managed: Set<String> = emptySet(), tombstones: Set<String> = emptySet()) =
        Directory(listOf(PickerPerson(OWNER_SEED)) + people, managed, emptyList(), "", tombstones)

    @Test fun ownerLinksToOwnerAndNamesMatchIgnoringCase() {
        val plan = autoPlan(dir(person("a1", "Mia")), dir(person("b1", "mia")), null)
        assertEquals(mapOf(owner to owner, "a1" to "b1"), plan.links)
        assertTrue(plan.addHere.isEmpty() && plan.addThere.isEmpty() && plan.automatic && plan.settings && plan.playback)
    }

    @Test fun unmatchedPeopleAreAddedOnBothSides() {
        val local = dir(person("a1", "Mia"))
        val remote = dir(person("b1", "Leo"))
        val plan = autoPlan(local, remote, null)
        val here = plan.addHere.single()
        val there = plan.addThere.single()
        assertEquals("b1", plan.links[here])
        assertEquals(there, plan.links["a1"])
        for (id in listOf(here, there)) assertTrue(id.matches(Regex("p[0-9a-f]{8}")) && id !in setOf("a1", "b1"))
        assertTrue(plan.valid(local, remote) && plan.reversed().valid(remote, local))
    }

    @Test fun mintedIdsAvoidTakenOnes() {
        val first = mintId("b1", emptySet())
        assertEquals(first, mintId("b1", setOf("a1")))
        val second = mintId("b1", setOf(first))
        assertTrue(second != first && second.matches(Regex("p[0-9a-f]{8}")))
    }

    @Test fun plansAreDeterministicFromBothSides() {
        val a = dir(person("a1", "Mia"), person("a2", "Sam"))
        val b = dir(person("b1", "Leo"), person("b2", "sam"))
        assertTrue(autoPlan(a, b, null).reversed().sameAs(autoPlan(b, a, null).copy(preferHere = false)))
    }

    @Test fun existingLinkSurvivesRename() {
        val previous = Plan(links = mapOf(owner to owner, "a1" to "b1"))
        val plan = autoPlan(dir(person("a1", "Ash")), dir(person("b1", "Ashley")), previous)
        assertEquals(mapOf(owner to owner, "a1" to "b1"), plan.links)
        assertTrue(plan.addHere.isEmpty() && plan.addThere.isEmpty())
    }

    @Test fun renameBeforeFirstDataKeepsThePendingAdd() {
        val first = autoPlan(dir(person("a1", "Sam")), dir(), null)
        val pending = first.addThere.single()
        val again = autoPlan(dir(person("a1", "Max")), dir(), first)
        assertEquals(setOf(pending), again.addThere)
        assertTrue(again.sameAs(first))
    }

    @Test fun aPendingAddWhoseNameIsNowTakenIsNameMatchedInstead() {
        val first = autoPlan(dir(), dir(person("b1", "Mia")), null)
        val pending = first.addHere.single()
        val local = dir(person("a1", "mia"))
        val remote = dir(person("b1", "Mia"))
        val again = autoPlan(local, remote, first)
        assertTrue(again.addHere.isEmpty() && pending !in again.links)
        assertEquals("b1", again.links["a1"])
        assertTrue(again.valid(local, remote))
        assertTrue(autoAccepts(again.reversed(), remote, local, first.reversed(), true, false, true))
        val theirs = autoPlan(remote, local, first.reversed())
        assertTrue(theirs.addThere.isEmpty())
        assertEquals("a1", theirs.links["b1"])
        assertTrue(autoAccepts(theirs.reversed(), local, remote, first, true, false, true))
    }

    @Test fun aPendingAddThatNoLongerFitsIsListedAsNotSynced() {
        val remote = dir(person("b1", "Mia"))
        val first = autoPlan(dir(), remote, null)
        val full = dir(person("a1", "A"), person("a2", "B"), person("a3", "C"), person("a4", "D"), person("a5", "E"))
        val again = autoPlan(full, remote, first)
        assertTrue(again.addHere.isEmpty() && first.addHere.single() !in again.links && "b1" !in again.links.values)
        assertTrue("Mia isn't synced: 6 people max" in again.leftOut(full, remote))
        assertTrue(again.valid(full, remote))
    }

    @Test fun pendingAddsThatCannotHappenWaitInsteadOfFailing() {
        val mia = OWNER_SEED.copy(id = ProfileId("a1"), name = "Mia")
        val adds = mapOf(
            "p00000001" to OWNER_SEED.copy(id = ProfileId("b1"), name = "mia"),
            "p00000002" to OWNER_SEED.copy(id = ProfileId("b2"), name = "Leo"),
            "p00000003" to null,
            "a1" to mia,
        )
        val (list, waiting) = addPending(listOf(OWNER_SEED, mia), adds)
        assertEquals(listOf(owner, "a1", "p00000002"), list.map { it.id.value })
        assertEquals(setOf("p00000001", "p00000003"), waiting)
        val crowd = (1..5).map { OWNER_SEED.copy(id = ProfileId("a$it"), name = "N$it") }
        val (same, full) = addPending(listOf(OWNER_SEED) + crowd, mapOf("p00000002" to adds["p00000002"]))
        assertEquals(6, same.size)
        assertEquals(setOf("p00000002"), full)
    }

    @Test fun newPersonJoinsAnExistingLinkWithoutChangingIt() {
        val previous = autoPlan(dir(person("a1", "Mia")), dir(person("b1", "Mia")), null)
        val plan = autoPlan(dir(person("a1", "Mia"), person("a2", "Zoe")), dir(person("b1", "Mia")), previous)
        assertEquals("b1", plan.links["a1"])
        assertEquals(plan.links["a2"], plan.addThere.single())
        assertFalse(plan.sameAs(previous))
    }

    @Test fun separateUserMismatchStillLinks() {
        val local = dir(person("a1", "Ashley"), managed = setOf("a1"))
        val remote = dir(person("b1", "Ashley"))
        val plan = autoPlan(local, remote, null)
        assertEquals("b1", plan.links["a1"])
        assertTrue(plan.valid(local, remote))
    }

    @Test fun overLimitAddsInProfileOrderAndListsWhoIsLeftOut() {
        val local = dir(person("a1", "A"), person("a2", "B"), person("a3", "C"), person("a4", "D"))
        val remote = dir(person("b1", "E"), person("b2", "F"), person("b3", "G"))
        val plan = autoPlan(local, remote, null)
        assertEquals(listOf("b1"), plan.addHere.map { plan.links.getValue(it) })
        assertEquals(setOf("a1", "a2"), plan.links.filterValues { it in plan.addThere }.keys)
        assertTrue(plan.complete(local, remote))
        assertEquals(
            listOf(
                "C isn't synced: 6 people max", "D isn't synced: 6 people max",
                "F isn't synced: 6 people max", "G isn't synced: 6 people max",
            ),
            plan.leftOut(local, remote),
        )
    }

    @Test fun aNameTakenOnTheOtherTvIsListedAndStillComplete() {
        val previous = Plan(links = mapOf(owner to owner, "a1" to "b1"))
        val local = dir(person("a1", "Ash"), person("a2", "Ashley"))
        val remote = dir(person("b1", "Ashley"))
        val plan = autoPlan(local, remote, previous)
        assertTrue(plan.addThere.isEmpty() && "a2" !in plan.links)
        assertTrue(plan.complete(local, remote))
        assertEquals(listOf("Ashley isn't synced: someone on the other TV has that name"), plan.leftOut(local, remote))
    }

    @Test fun addHereIsInvalidOnceSomeoneHereHasThatName() {
        val plan = autoPlan(dir(), dir(person("b1", "Leo")), null)
        assertFalse(plan.valid(dir(person("x1", "leo")), dir(person("b1", "Leo"))))
    }

    @Test fun reversedSwapsEveryHereAndThereList() {
        val plan = Plan(
            links = mapOf("p00000001" to "b1", "a1" to "p00000002"), addHere = setOf("p00000001"),
            addThere = setOf("p00000002"), removeHere = setOf("a9"), skipThere = setOf("b9"),
        )
        val back = plan.reversed()
        assertEquals(setOf("p00000002"), back.addHere)
        assertEquals(setOf("p00000001"), back.addThere)
        assertEquals(setOf("a9"), back.removeThere)
        assertEquals(setOf("b9"), back.skipHere)
    }

    @Test fun tombstonedPersonIsRemovedThereInsteadOfAddedBack() {
        val previous = Plan(links = mapOf(owner to owner, "a1" to "b1"))
        val local = dir(tombstones = setOf("a1"))
        val remote = dir(person("b1", "Mia"))
        val plan = autoPlan(local, remote, previous)
        assertEquals(setOf("b1"), plan.removeThere)
        assertTrue(plan.addHere.isEmpty() && "b1" !in plan.links.values)
        val separate = autoPlan(local, dir(person("b1", "Mia"), managed = setOf("b1")), previous)
        assertEquals(setOf("b1"), separate.skipThere)
        assertTrue(separate.removeThere.isEmpty())
    }

    @Test fun autoAcceptTakesARemovalOnlyWhenBackedByATombstone() {
        val previous = Plan(links = mapOf(owner to owner, "b1" to "a1"))
        val local = dir(person("b1", "Mia"))
        val remote = dir(tombstones = setOf("a1"))
        val mine = autoPlan(remote, local, previous.reversed()).reversed()
        assertEquals(setOf("b1"), mine.removeHere)
        assertTrue(autoAccepts(mine, local, remote, previous, true, false, true))
        assertFalse(autoAccepts(mine, local, remote.copy(tombstones = emptySet()), previous, true, false, true))
    }

    private fun withAccounts(directory: Directory, vararg accounts: String) = directory.copy(accounts = accounts.toList())

    @Test fun firstLinkKeepsDataFromTheTvWithMoreAccounts() {
        val local = withAccounts(dir(person("a1", "Mia")), "Steam")
        val remote = withAccounts(dir(person("b1", "Leo")), "Plex · Home", "Steam")
        assertFalse(firstLinkPlan(local, remote).preferHere)
        assertTrue(firstLinkPlan(remote, local).preferHere)
    }

    @Test fun firstLinkTieKeepsTheProposersData() {
        val local = withAccounts(dir(person("a1", "Mia")), "Steam")
        val remote = withAccounts(dir(person("b1", "Leo")), "Plex · Home")
        assertTrue(firstLinkPlan(local, remote).preferHere)
    }

    @Test fun firstLinkIsAcceptedOnlyWithTheAgreedWinner() {
        val proposer = withAccounts(dir(person("a1", "Mia")))
        val receiver = withAccounts(dir(person("b1", "Leo")), "Plex · Home")
        val plan = firstLinkPlan(proposer, receiver)
        assertTrue(plan.valid(proposer, receiver))
        assertTrue(agreesOnFirstLink(plan, proposer, receiver))
        assertFalse(agreesOnFirstLink(plan.copy(preferHere = !plan.preferHere), proposer, receiver))
        assertTrue(autoAccepts(plan.reversed(), receiver, proposer, null, true, setup = true, fromLowerId = true))
    }

    @Test fun onlyTheLowerIdProposes() {
        assertTrue(proposes("A", "B"))
        assertFalse(proposes("B", "A"))
    }

    @Test fun autoAcceptRules() {
        val local = dir(person("b1", "Mia"))
        val remote = dir(person("a1", "Mia"), person("a2", "Leo"))
        val previous = Plan(links = mapOf(owner to owner, "b1" to "a1"))
        val mine = autoPlan(remote, local, previous.reversed()).reversed()
        assertTrue(autoAccepts(mine, local, remote, previous, enabled = true, setup = false, fromLowerId = true))
        assertFalse(autoAccepts(mine, local, remote, previous, enabled = false, setup = false, fromLowerId = true))
        val dropped = mine.copy(links = mine.links - "b1")
        assertFalse(autoAccepts(dropped, local, remote, previous, true, false, true))
        assertFalse(autoAccepts(mine.copy(links = mine.links - owner), local, remote, previous, true, false, true))
        assertFalse(autoAccepts(mine.copy(automatic = false), local, remote, previous, true, false, true))
        assertFalse(autoAccepts(mine, local, remote, null, true, setup = false, fromLowerId = true))
        assertTrue(autoAccepts(mine, local, remote, null, true, setup = true, fromLowerId = true))
    }

    @Test fun autoAcceptRefusesAPlanFromTheHigherId() {
        val local = dir(person("b1", "Mia"))
        val remote = dir(person("a1", "Mia"))
        val previous = Plan(links = mapOf(owner to owner, "b1" to "a1"))
        val mine = autoPlan(remote, local, previous.reversed()).reversed()
        assertFalse(autoAccepts(mine, local, remote, previous, enabled = true, setup = false, fromLowerId = false))
    }

    @Test fun deletedHereIsRemovedThereAndNotAddedBack() {
        val previous = Plan(links = mapOf(owner to owner, "a1" to "b1"))
        val local = dir(tombstones = setOf("a1"))
        val remote = dir(person("b1", "Mia"))
        val plan = autoPlan(local, remote, previous)
        assertEquals(setOf("b1"), plan.removeThere)
        assertFalse("b1" in plan.links.values)
        assertTrue(plan.addHere.isEmpty())
        assertTrue(plan.complete(local, remote))
    }

    @Test fun deletionReachesTheOtherTvWhenItProposes() {
        val previous = Plan(links = mapOf(owner to owner, "b1" to "a1"))
        val local = dir(person("b1", "Mia"))
        val remote = dir(tombstones = setOf("a1"))
        val plan = autoPlan(local, remote, previous)
        assertEquals(setOf("b1"), plan.removeHere)
        assertTrue(plan.valid(local, remote) && plan.addThere.isEmpty())
        assertTrue(autoAccepts(plan.reversed(), remote, local, previous.reversed(), true, false, true))
    }

    @Test fun pendingRemovalSurvivesReplanAfterTheTombstoneIsPruned() {
        val previous = Plan(links = mapOf(owner to owner, "a1" to "b1"))
        val remote = dir(person("b1", "Mia"))
        val first = autoPlan(dir(tombstones = setOf("a1")), remote, previous)
        val again = autoPlan(dir(), remote, first)
        assertEquals(setOf("b1"), again.removeThere)
        assertTrue(again.addHere.isEmpty() && again.sameAs(first))
        assertTrue(autoAccepts(again.reversed(), remote, dir(), first.reversed(), true, false, true))
        assertTrue(autoPlan(dir(), dir(), first).removeThere.isEmpty())
    }

    @Test fun deletingSomeoneWhoIsSeparateThereSkipsInsteadOfRemoving() {
        val previous = Plan(links = mapOf(owner to owner, "a1" to "b1"))
        val remote = dir(person("b1", "Ashley"), managed = setOf("b1"))
        val plan = autoPlan(dir(tombstones = setOf("a1")), remote, previous)
        assertTrue(plan.removeThere.isEmpty())
        assertEquals(setOf("b1"), plan.skipThere)
        assertTrue(autoPlan(dir(), remote, plan).addHere.isEmpty())
    }

    @Test fun aTombstoneForSomeoneWhoIsBackHereRemovesNoOne() {
        val previous = Plan(links = mapOf(owner to owner, "a1" to "b1"))
        val local = dir(person("a1", "Mia"), tombstones = setOf("a1"))
        val remote = dir(person("b1", "Mia"))
        val plan = autoPlan(local, remote, previous)
        assertTrue(plan.removeThere.isEmpty() && plan.skipThere.isEmpty())
        assertEquals("b1", plan.links["a1"])
        val theirs = autoPlan(remote, local, previous.reversed())
        assertTrue(theirs.removeHere.isEmpty())
        assertEquals("a1", theirs.links["b1"])
        val removal = Plan(links = mapOf(owner to owner), removeThere = setOf("b1"), automatic = true)
        assertFalse(autoAccepts(removal.reversed(), remote, local, previous.reversed(), true, false, true))
        assertTrue(autoAccepts(removal.reversed(), remote, dir(tombstones = setOf("a1")), previous.reversed(), true, false, true))
    }

    @Test fun directoriesOnlyCarryTombstonesForPeopleWhoAreGone() {
        assertEquals(setOf("a2"), absentTombstones(setOf("a1", "a2"), listOf(owner, "a1")))
    }

    @Test fun removalWithoutATombstoneIsRefused() {
        val previous = Plan(links = mapOf(owner to owner, "b1" to "a1"))
        val forged = Plan(links = mapOf(owner to owner), removeHere = setOf("b1"), automatic = true)
        assertFalse(autoAccepts(forged, dir(person("b1", "Mia")), dir(person("a1", "Mia")), previous, true, false, true))
    }

    @Test fun tombstonesArePrunedOnceNoAgreementLinksThem() {
        val linked = Agreement("pair", Plan(links = mapOf(owner to owner, "a1" to "b1")))
        assertEquals(setOf("a1"), pruneTombstones(setOf("a1", "a2"), listOf(linked)))
        assertTrue(pruneTombstones(setOf("a1"), emptyList()).isEmpty())
    }

    @Test fun manualStartIsAnInvitationForEveryoneThatNeedsReview() {
        val local = dir(person("a1", "Mia"), person("a2", "Sam"))
        val remote = dir(person("b1", "mia"), person("b2", "Leo"))
        val plan = invitationPlan(local, remote)
        assertFalse(plan.automatic)
        assertTrue(plan.canApprove(local, remote))
        assertEquals("b1", plan.links["a1"])
        assertEquals("b2", plan.links.getValue(plan.addHere.single()))
        assertEquals(plan.addThere.single(), plan.links["a2"])
        assertFalse(autoAccepts(plan.reversed(), remote, local, null, enabled = true, setup = true, fromLowerId = true))
    }

    @Test fun switchOffBlocksDataPulseMediaAndPersonal() {
        for (kind in listOf(Kind.DATA, Kind.PULSE, Kind.MEDIA, Kind.PERSONAL)) assertFalse(syncAllows(kind, false))
        for (kind in Kind.entries) assertTrue(syncAllows(kind, true))
        assertTrue(syncAllows(Kind.DIRECTORY, false) && syncAllows(Kind.DETACH, false))
    }
}
