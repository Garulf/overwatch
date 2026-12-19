package com.garulf.overwatch.sync

import com.garulf.overwatch.profile.MAX_NAME_LENGTH
import com.garulf.overwatch.profile.MAX_PROFILES
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerPerson
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.sync.data.SCHEMA
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.encodeUtf8

internal const val HEARTBEAT_MS = 15_000L
internal const val PRESENCE_TTL_MS = 3 * HEARTBEAT_MS

@Serializable
internal data class Directory(
    val people: List<PickerPerson>,
    val managed: Set<String>,
    val accounts: List<String>,
    val preferences: String,
    val tombstones: Set<String> = emptySet(),
) {
    fun person(id: String?) = people.singleOrNull { it.id == id }

    fun sharedAccounts(profiles: Collection<String>, settings: Boolean) = accounts.filter { account ->
        if (account.startsWith("YouTube · ")) {
            people.any { it.id in profiles && account.startsWith("YouTube · ${it.name} · ") }
        } else settings
    }

    fun valid() = people.size in 1..MAX_PROFILES && person(OWNER_SEED.id.value) != null &&
        people.all { person(it.id) != null && it.id.length in 1..64 && it.name.length in 1..MAX_NAME_LENGTH } &&
        managed.all { person(it) != null && it != OWNER_SEED.id.value } &&
        accounts.size <= 16 && accounts.all { it.length <= 160 } && preferences.length <= 1024 &&
        tombstones.size <= 64 && tombstones.all { it.length in 1..64 }
}

@Serializable
internal data class SetupScope(val profiles: Boolean = true, val settings: Boolean = true) {
    fun allows(plan: Plan) = !plan.preferHere && (profiles || plan.links.isEmpty()) &&
        (settings || !plan.settings) && (!plan.playback || plan.links.isNotEmpty())
}

@Serializable
internal data class Plan(
    val id: String = UUID.randomUUID().toString(),
    val links: Map<String, String>,
    val addHere: Set<String> = emptySet(),
    val addThere: Set<String> = emptySet(),
    val removeHere: Set<String> = emptySet(),
    val removeThere: Set<String> = emptySet(),
    val skipHere: Set<String> = emptySet(),
    val skipThere: Set<String> = emptySet(),
    val preferHere: Boolean = true,
    val settings: Boolean = true,
    val playback: Boolean = true,
    val localReview: String = "",
    val remoteReview: String = "",
    val automatic: Boolean = false,
) {
    fun reviewed(local: Directory, remote: Directory) = copy(
        localReview = fingerprint(local),
        remoteReview = fingerprint(remote),
    )

    private fun fingerprint(directory: Directory) =
        Json.encodeToString(directory.copy(managed = directory.managed.toSortedSet())).encodeUtf8().sha256().hex()

    fun canApprove(local: Directory, remote: Directory) = valid(local, remote) && this == reviewed(local, remote)

    fun valid(local: Directory, remote: Directory): Boolean {
        if (!local.valid() || !remote.valid() || id.length != 36) return false
        if (links.size > MAX_PROFILES || links.values.toSet().size != links.size) return false
        if (links.isEmpty() && !settings || !links.keys.containsAll(addHere) || !links.values.containsAll(addThere)) return false
        if (addHere.any { here -> links.getValue(here) in addThere }) return false
        if (local.people.size + addHere.size > MAX_PROFILES || remote.people.size + addThere.size > MAX_PROFILES) return false
        if (!droppable(removeHere + skipHere, local, links.keys) || !droppable(removeThere + skipThere, remote, links.values)) {
            return false
        }
        return links.all { (here, there) ->
            val mine = local.person(here)
            val theirs = remote.person(there)
            val validHere = if (here in addHere) theirs != null && addable(here, local, theirs) else mine != null
            val validThere = if (there in addThere) mine != null && addable(there, remote, mine) else theirs != null
            validHere && validThere && ProfileId(here).isOwner == ProfileId(there).isOwner
        }
    }

    private fun addable(id: String, side: Directory, person: PickerPerson) = id.matches(Regex("p[0-9a-f]{8}")) &&
        side.person(id) == null && side.people.none { it.name.equals(person.name, ignoreCase = true) }

    private fun droppable(ids: Set<String>, side: Directory, linked: Collection<String>) =
        ids.all { side.person(it) != null && !ProfileId(it).isOwner && it !in linked }

    fun reversed() = copy(
        links = links.entries.associate { it.value to it.key },
        addHere = addThere,
        addThere = addHere,
        removeHere = removeThere,
        removeThere = removeHere,
        skipHere = skipThere,
        skipThere = skipHere,
        preferHere = !preferHere,
        localReview = remoteReview,
        remoteReview = localReview,
    )

    fun sameAs(other: Plan) = copy(id = "", localReview = "", remoteReview = "") ==
        other.copy(id = "", localReview = "", remoteReview = "")

    fun complete(local: Directory, remote: Directory) = unlinked(local, remote).all { it.second != null }

    fun leftOut(local: Directory, remote: Directory) = unlinked(local, remote).mapNotNull { (name, reason) ->
        reason?.let { "$name isn't synced: $it" }
    }

    private fun unlinked(local: Directory, remote: Directory): List<Pair<String, String?>> =
        reasons(local, links.keys, removeHere + skipHere, remote, addThere.size) +
            reasons(remote, links.values.toSet(), removeThere + skipThere, local, addHere.size)

    private fun reasons(
        side: Directory,
        linked: Set<String>,
        dropped: Set<String>,
        other: Directory,
        adding: Int,
    ): List<Pair<String, String?>> = side.people.filter { it.id !in linked && it.id !in dropped }.map { person ->
        person.name to when {
            other.people.size + adding >= MAX_PROFILES -> "$MAX_PROFILES people max"
            other.people.any { it.name.equals(person.name, ignoreCase = true) } -> "someone on the other TV has that name"
            else -> null
        }
    }
}

@Serializable
internal data class Agreement(
    val pairing: String,
    val plan: Plan,
    val initial: Boolean = true,
    val synced: Long? = null,
    val conflicts: List<String> = emptyList(),
    val fresh: Set<String> = emptySet(),
) {
    val route get() = pairing + "/" + plan.id
}

/** People [next] links who already had a copy on both TVs, so neither copy's data comes from the other yet. */
internal fun newlyMet(previous: Plan, next: Plan): Set<String> = next.links.filter { (here, there) ->
    previous.links[here] != there && here !in next.addHere && there !in next.addThere
}.keys

@Serializable
internal class LinkBook(
    val links: Map<String, Agreement>,
    val approvals: Map<String, Agreement>,
    val tombstones: Set<String> = emptySet(),
)

private val savedLinks = Json { ignoreUnknownKeys = true }

internal fun decodeLinkBook(raw: String): LinkBook = savedLinks.decodeFromString(raw)

internal fun absentTombstones(tombstones: Set<String>, people: Collection<String>): Set<String> = tombstones - people.toSet()

internal fun pruneTombstones(tombstones: Set<String>, agreements: Collection<Agreement>): Set<String> =
    tombstones.filterTo(linkedSetOf()) { id -> agreements.any { id in it.plan.links } }

@Serializable
internal enum class Kind { DIRECTORY, PROPOSE, ACCEPT, REJECT, RETRY, PULSE, DATA, MEDIA, PERSONAL, DETACH }

@Serializable
internal class Packet(
    val kind: Kind,
    val link: String = "",
    val viewer: String? = null,
    val payload: String = "",
    val playback: Boolean = false,
    val setup: SetupScope? = null,
    val schema: Int = 1,
    val reviewing: Boolean = false,
)

internal fun Packet.outdated() = schema != SCHEMA

internal fun Packet.stamped() = Packet(kind, link, viewer, payload, playback, setup, SCHEMA, reviewing)

private val syncedKinds = setOf(Kind.DATA, Kind.PULSE, Kind.MEDIA, Kind.PERSONAL)

internal fun syncAllows(kind: Kind, enabled: Boolean) = enabled || kind !in syncedKinds

/** Remember each outgoing page so cycling through a large library doesn't continuously trigger replies. */
internal class SyncMemory {
    private val sent = mutableMapOf<String, MutableMap<Int, String>>()
    private val received = mutableMapOf<String, String>()
    private val requested = mutableMapOf<String, MutableSet<Int>>()
    private var enabled = false

    fun isSent(peer: String, hash: String, offset: Int = 0) =
        offset !in requested[peer].orEmpty() && sent[peer]?.get(offset) == hash

    /** A RETRY with unchanged data must not trigger another RETRY in return. */
    fun markSent(peer: String, hash: String, offset: Int = 0): Boolean {
        requested[peer]?.remove(offset)
        return sent.getOrPut(peer) { mutableMapOf() }.put(offset, hash) != hash
    }

    fun isReceived(peer: String, hash: String) = received[peer] == hash
    fun markReceived(peer: String, hash: String) { received[peer] = hash }
    fun resend(peer: String) { requested[peer] = sent[peer].orEmpty().keys.toMutableSet() }
    fun reread(peer: String) { received.remove(peer) }

    fun forget(peer: String) {
        sent.remove(peer)
        requested.remove(peer)
        received.remove(peer)
    }

    /**
     * True when sync has just turned on. Peers dropped DATA while it was off, so everything is forgotten and the
     * caller asks each linked peer to send again.
     */
    fun switch(on: Boolean): Boolean {
        val resumed = on && !enabled
        enabled = on
        if (resumed) {
            sent.clear()
            requested.clear()
            received.clear()
        }
        return resumed
    }
}

internal data class Presence(val viewer: String?, val time: Long, val playback: Boolean)

internal fun roomsFor(
    names: Map<String, String>,
    presence: Map<String, Presence>,
    now: Long,
): Map<ProfileId, List<String>> = names.entries.mapNotNull { (peer, name) ->
    val status = presence[peer] ?: return@mapNotNull null
    val viewer = status.viewer ?: return@mapNotNull null
    if (now - status.time !in 0 until PRESENCE_TTL_MS) return@mapNotNull null
    ProfileId(viewer) to name
}.groupBy({ it.first }, { it.second })

internal fun linkedViewer(agreement: Agreement?, message: Packet): String? {
    if (agreement == null || agreement.plan.id != message.link || agreement.conflicts.isNotEmpty() || message.reviewing) return null
    val remote = message.viewer ?: return null
    return agreement.plan.links.entries.singleOrNull { it.value == remote }?.key
}

internal fun mediaPeers(
    viewer: String?,
    links: Map<String, Agreement>,
    connected: Map<String, String>,
    enabled: Boolean,
): Map<String, String> {
    if (!enabled || viewer == null) return emptyMap()
    return connected.filterKeys { peer ->
        val link = links[peer]
        link != null && !link.initial && link.conflicts.isEmpty() && link.plan.playback && viewer in link.plan.links
    }
}

internal enum class MediaRoute { LIVE, PARK, HOLD_FOR_USER, DROP }

internal fun mediaRoute(
    person: String,
    viewer: String?,
    foreground: Boolean,
    separate: Boolean,
    bridgeViewer: String? = null,
): MediaRoute = when {
    separate && person != bridgeViewer -> MediaRoute.HOLD_FOR_USER
    separate -> MediaRoute.DROP
    foreground && person == viewer -> MediaRoute.LIVE
    else -> MediaRoute.PARK
}
