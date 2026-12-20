package com.garulf.overwatch.sync

import com.garulf.overwatch.profile.MAX_PROFILES
import com.garulf.overwatch.profile.NameCheck
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerPerson
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.checkName
import com.garulf.overwatch.sync.data.digest

internal fun mintId(seed: String, taken: Set<String>): String =
    generateSequence(0) { it + 1 }.map { "p" + digest("$seed/$it").take(8) }.first { it !in taken }

internal fun proposes(ownId: String, peerId: String): Boolean = ownId < peerId

internal fun autoPlan(local: Directory, remote: Directory, previous: Plan?): Plan {
    val owner = OWNER_SEED.id.value
    val links = linkedMapOf(owner to owner)
    val addHere = linkedSetOf<String>()
    val addThere = linkedSetOf<String>()
    val removeHere = previous?.removeHere.orEmpty().filterTo(linkedSetOf<String>()) { local.person(it) != null }
    val removeThere = previous?.removeThere.orEmpty().filterTo(linkedSetOf<String>()) { remote.person(it) != null }
    val skipHere = previous?.skipHere.orEmpty().filterTo(linkedSetOf<String>()) { local.person(it) != null }
    val skipThere = previous?.skipThere.orEmpty().filterTo(linkedSetOf<String>()) { remote.person(it) != null }
    val pendingAddsHere = previous?.addHere.orEmpty()
    val pendingAddsThere = previous?.addThere.orEmpty()

    for ((here, there) in previous?.links.orEmpty()) {
        if (here == owner || there == owner) continue
        val hereExists = local.person(here) != null
        val thereExists = remote.person(there) != null
        val pendingHere = !hereExists && here in pendingAddsHere && remote.person(there)?.fitsOn(local, addHere.size) == true
        val pendingThere = !thereExists && there in pendingAddsThere && local.person(here)?.fitsOn(remote, addThere.size) == true
        when {
            here in local.tombstones && !hereExists && thereExists -> if (there in remote.managed) skipThere += there else removeThere += there
            there in remote.tombstones && !thereExists && hereExists -> if (here in local.managed) skipHere += here else removeHere += here
            (hereExists || thereExists) && (hereExists || pendingHere) && (thereExists || pendingThere) -> {
                links[here] = there
                if (pendingHere) addHere += here
                if (pendingThere) addThere += there
            }
        }
    }

    fun freeHere(person: PickerPerson) = person.id !in links.keys && person.id !in removeHere && person.id !in skipHere
    fun freeThere(person: PickerPerson) = person.id !in links.values && person.id !in removeThere && person.id !in skipThere

    for (other in remote.people) {
        if (!freeThere(other)) continue
        val match = local.people.firstOrNull { freeHere(it) && it.name.equals(other.name, ignoreCase = true) } ?: continue
        links[match.id] = other.id
    }

    val taken = (local.people.map { it.id } + remote.people.map { it.id } + links.keys + links.values).toMutableSet()
    val namesHere = (local.people.map { it.name } + addHere.mapNotNull { remote.person(links[it])?.name }).toMutableList()
    for (other in remote.people) {
        if (!freeThere(other) || namesHere.any { it.equals(other.name, ignoreCase = true) }) continue
        if (local.people.size + addHere.size >= MAX_PROFILES) break
        val id = mintId(other.id, taken)
        taken += id
        addHere += id
        namesHere += other.name
        links[id] = other.id
    }
    val reverse = links.entries.associate { it.value to it.key }
    val namesThere = (remote.people.map { it.name } + addThere.mapNotNull { local.person(reverse[it])?.name }).toMutableList()
    for (person in local.people) {
        if (!freeHere(person) || namesThere.any { it.equals(person.name, ignoreCase = true) }) continue
        if (remote.people.size + addThere.size >= MAX_PROFILES) break
        val id = mintId(person.id, taken)
        taken += id
        addThere += id
        namesThere += person.name
        links[person.id] = id
    }

    return Plan(
        links = links.toMap(),
        addHere = addHere,
        addThere = addThere,
        removeHere = removeHere,
        removeThere = removeThere,
        skipHere = skipHere,
        skipThere = skipThere,
        preferHere = previous?.preferHere ?: true,
        settings = true,
        playback = true,
        automatic = true,
    )
}

private fun PickerPerson.fitsOn(side: Directory, adding: Int) =
    side.people.size + adding < MAX_PROFILES && side.people.none { it.name.equals(name, ignoreCase = true) }

/** Adds each pending person who still fits; the ids left over wait for a later packet or a new plan. */
internal fun addPending(current: List<Profile>, adds: Map<String, Profile?>): Pair<List<Profile>, Set<String>> {
    val list = current.toMutableList()
    val waiting = linkedSetOf<String>()
    for ((id, person) in adds) {
        when {
            list.any { it.id.value == id } -> Unit
            person != null && list.size < MAX_PROFILES && checkName(person.name, list) is NameCheck.Ok ->
                list += person.copy(id = ProfileId(id))
            else -> waiting += id
        }
    }
    return list to waiting
}

/** On a first link without a pairing setup, the TV with more connected accounts keeps its data; a tie keeps the proposer's. */
private fun proposerKeepsData(proposer: Directory, other: Directory) = proposer.accounts.size >= other.accounts.size

internal fun firstLinkPlan(local: Directory, remote: Directory): Plan =
    autoPlan(local, remote, null).copy(preferHere = proposerKeepsData(local, remote)).reviewed(local, remote)

internal fun agreesOnFirstLink(plan: Plan, proposer: Directory, receiver: Directory) =
    plan.preferHere == proposerKeepsData(proposer, receiver)

internal fun invitationPlan(local: Directory, remote: Directory): Plan =
    autoPlan(local, remote, null).copy(automatic = false).reviewed(local, remote)

internal fun autoAccepts(
    plan: Plan,
    local: Directory,
    remote: Directory,
    previous: Plan?,
    enabled: Boolean,
    setup: Boolean,
    fromLowerId: Boolean,
): Boolean {
    val owner = OWNER_SEED.id.value
    if (!enabled || !fromLowerId || !plan.automatic || plan.links[owner] != owner) return false
    if (!plan.valid(local, remote) || !plan.complete(local, remote)) return false
    val dropsHere = plan.removeHere + plan.skipHere
    val dropsThere = plan.removeThere + plan.skipThere
    if (previous == null) return setup && dropsHere.isEmpty() && dropsThere.isEmpty()
    val tombstonedThere = dropsHere.all { here ->
        here in previous.skipHere || here in previous.removeHere ||
            previous.links[here]?.let { it in remote.tombstones && remote.person(it) == null } == true
    }
    val tombstonedHere = dropsThere.all { there ->
        there in previous.skipThere || there in previous.removeThere ||
            previous.links.any { (here, linked) -> linked == there && here in local.tombstones && local.person(here) == null }
    }
    val kept = previous.links.all { (here, there) ->
        plan.links[here] == there || local.person(here) == null || remote.person(there) == null ||
            here in dropsHere || there in dropsThere
    }
    return tombstonedThere && tombstonedHere && kept
}
