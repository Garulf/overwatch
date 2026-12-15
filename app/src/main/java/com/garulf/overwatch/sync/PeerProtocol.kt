package com.garulf.overwatch.sync

import com.garulf.overwatch.profile.MAX_NAME_LENGTH
import com.garulf.overwatch.profile.MAX_PROFILES
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerPerson
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner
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
        accounts.size <= 16 && accounts.all { it.length <= 160 } && preferences.length <= 1024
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
    val preferHere: Boolean = true,
    val settings: Boolean = true,
    val playback: Boolean = true,
    val localReview: String = "",
    val remoteReview: String = "",
    val managed: Set<String> = emptySet(),
) {
    fun reviewed(local: Directory, remote: Directory) = copy(
        localReview = fingerprint(local),
        remoteReview = fingerprint(remote),
        managed = links.keys.intersect(local.managed),
    )

    private fun fingerprint(directory: Directory) =
        Json.encodeToString(directory.copy(managed = directory.managed.toSortedSet())).encodeUtf8().sha256().hex()

    fun canApprove(local: Directory, remote: Directory) = valid(local, remote) && this == reviewed(local, remote)

    fun stillMatches(managedIds: Set<String>) = managed == links.keys.intersect(managedIds)

    fun valid(local: Directory, remote: Directory): Boolean {
        if (!local.valid() || !remote.valid() || id.length != 36) return false
        if (links.size > MAX_PROFILES || links.values.toSet().size != links.size) return false
        if (links.isEmpty() && !settings || !links.keys.containsAll(addHere)) return false
        if (local.people.size + addHere.size > MAX_PROFILES) return false
        return links.all { (here, there) ->
            val other = remote.person(there) ?: return@all false
            val add = here in addHere
            val validPerson = if (add) {
                here.matches(Regex("p[0-9a-f]{8}")) && local.person(here) == null &&
                    local.people.none { it.name.equals(other.name, ignoreCase = true) }
            } else local.person(here) != null
            validPerson && ProfileId(here).isOwner == ProfileId(there).isOwner &&
                (here in local.managed) == (there in remote.managed)
        }
    }

    fun reversed() = copy(
        links = links.entries.associate { it.value to it.key },
        preferHere = !preferHere,
        addHere = emptySet(),
        localReview = remoteReview,
        remoteReview = localReview,
        managed = managed.map { links.getValue(it) }.toSet(),
    )
}

@Serializable
internal data class Agreement(
    val pairing: String,
    val plan: Plan,
    val initial: Boolean = true,
    val synced: Long? = null,
    val conflicts: List<String> = emptyList(),
) {
    val route get() = pairing + "/" + plan.id
}

@Serializable
internal class LinkBook(
    val links: Map<String, Agreement>,
    val approvals: Map<String, Agreement>,
)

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
)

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
    if (agreement == null || agreement.plan.id != message.link || agreement.conflicts.isNotEmpty()) return null
    val remote = message.viewer ?: return null
    return agreement.plan.links.entries.singleOrNull { it.value == remote }?.key
}
