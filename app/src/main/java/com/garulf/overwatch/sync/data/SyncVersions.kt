package com.garulf.overwatch.sync.data

import com.garulf.overwatch.profile.PickerRule
import com.garulf.overwatch.settings.DEFAULT_LOCKED_AREAS
import com.garulf.overwatch.settings.encodeLockedAreas
import com.garulf.overwatch.status.StatusSettings
import com.garulf.overwatch.stream.StreamingSettings
import com.garulf.overwatch.update.UpdateInterval
import com.garulf.overwatch.youtube.sanitizeChannels
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.encodeUtf8

internal enum class SyncPreference { MERGE, LOCAL, REMOTE }

@Serializable
internal data class Version(val writer: String, val seen: Map<String, Long>) {
    fun validate() {
        require(writer in seen && seen.size <= 64)
        require(seen.all { (id, counter) -> id.length == 36 && counter in 1..1_000_000_000_000L })
    }

    fun includes(other: Version) = other.seen.all { (id, count) -> seen.getOrDefault(id, 0) >= count }

    fun join(other: Version): Version {
        if (includes(other)) return this
        val clocks = seen.toMutableMap()
        other.seen.forEach { (id, count) -> clocks[id] = maxOf(clocks.getOrDefault(id, 0), count) }
        return copy(seen = clocks)
    }

    fun next(origin: String): Version = Version(origin, seen + (origin to (seen.values.max() + 1)))

    companion object {
        fun first(origin: String) = Version(origin, mapOf(origin to 1L))
    }
}

@Serializable
internal data class Field(val value: String?, val version: Version) {
    override fun toString() = "Field(***)"
}

@Serializable
internal class SyncPacket(
    val schema: Int,
    val groups: Map<String, Map<String, Field>>,
    val retired: Set<String>,
    val personalOnly: Boolean,
)

internal fun digest(value: String): String = value.encodeUtf8().sha256().hex()

// Store fingerprints, not a second copy of PINs and bearer credentials.
@Serializable
internal data class Record(
    val hash: String?,
    val version: Version,
    val from: String? = null,
    val suppressed: Boolean = false,
    val grantId: String? = null,
)

@Serializable
internal data class Journal(
    val origin: String,
    val records: MutableMap<String, MutableMap<String, Record>> = mutableMapOf(),
    val retired: MutableSet<String> = mutableSetOf(),
) {
    constructor() : this(UUID.randomUUID().toString())

    fun observe(group: String, key: String, value: String?): Record {
        val known = records.getOrPut(group) { mutableMapOf() }
        val previous = known[key]
        val hash = value?.let(::digest)
        if (previous != null && previous.hash == hash) return previous
        val version = previous?.version?.next(origin) ?: Version.first(origin)
        val grant = grantId(key, value)
        val source = previous?.from?.takeIf { grant != null && previous.grantId == grant }
        val suppress = isGrant(key) && previous != null && hash == null && previous.grantId !in retired
        return Record(hash, version, source, suppress, grant)
            .also { known[key] = it }
    }
}

internal const val PIN = "pin"
internal const val PLEX = "plex"
internal const val PLEX_USER = "plexUser"
internal const val YOUTUBE = "youtube"
internal const val STEAM = "steamKey"
internal const val GRID = "gridKey"
internal const val APP = "app/"
internal const val DEFAULT = "default/"
internal const val HIDDEN = "hidden"
internal const val PINNED = "pinned"

private val grants = setOf(PLEX, PLEX_USER, YOUTUBE, STEAM, GRID)
internal fun isGrant(key: String) = key in grants

internal fun grantId(key: String, value: String?): String? {
    if (value == null) return null
    val token = when (key) {
        YOUTUBE -> Json.decodeFromString<YouTubeGrant>(value).account.refreshToken
        PLEX -> Json.decodeFromString<PlexGrant>(value).account
        PLEX_USER -> Json.decodeFromString<HomeGrant>(value).run { token ?: link.uuid }
        GRID, STEAM -> value
        else -> null
    }
    return token?.let(::digest)
}

/** A null result leaves both local choices intact until the owner picks a side. */
internal fun resolve(
    key: String,
    local: Field,
    remote: Field,
    preference: SyncPreference,
    origin: String,
): Field? {
    if (local.version.includes(remote.version)) return local
    if (key == PIN && local.value != null && remote.value == null && remote.version != Version.first(remote.version.writer)) {
        return when (preference) {
            SyncPreference.MERGE -> null
            SyncPreference.LOCAL -> Field(local.value, local.version.join(remote.version).next(origin))
            SyncPreference.REMOTE -> Field(null, remote.version.join(local.version).next(origin))
        }
    }
    if (remote.version.includes(local.version)) return remote
    val same = local.value == remote.value
    val protected = key == PIN || isGrant(key) && grantId(key, local.value) != grantId(key, remote.value)
    val chosen = when {
        same -> maxOf(local, remote, precedence)
        isGrant(key) && local.value == null -> remote
        isGrant(key) && remote.value == null -> local
        key == PIN && local.value == null && local.version == Version.first(origin) -> remote
        key == PIN && remote.value == null && remote.version == Version.first(remote.version.writer) -> local
        preference == SyncPreference.LOCAL -> local
        preference == SyncPreference.REMOTE -> remote
        local.untouchedDefault(key) -> remote
        remote.untouchedDefault(key) -> local
        protected -> return null
        key.startsWith(APP) && local.value == HIDDEN -> local
        key.startsWith(APP) && remote.value == HIDDEN -> remote
        else -> maxOf(local, remote, precedence)
    }
    val joined = chosen.version.join(if (chosen === local) remote.version else local.version)
    val resolved = !same && preference != SyncPreference.MERGE
    return Field(chosen.value, if (resolved) joined.next(origin) else joined)
}

/**
 * Two copies of a person meet for the first time inside an existing agreement. Both TVs pass the same [winner] side,
 * so concurrent lists combine with the winner's entries first and other fields take the winner's value. PINs and
 * sign-ins still wait for the owner.
 */
internal fun meet(key: String, local: Field, remote: Field, winner: SyncPreference, origin: String): Field? {
    val concurrent = !local.version.includes(remote.version) && !remote.version.includes(local.version)
    return when {
        !concurrent || local.value == remote.value || key == PIN || isGrant(key) ->
            resolve(key, local, remote, SyncPreference.MERGE, origin)
        key == ORDER || key == CHANNELS -> {
            val (first, second) = if (winner == SyncPreference.LOCAL) local to remote else remote to local
            Field(combine(key, first.value, second.value), local.version.join(remote.version).next(origin))
        }
        else -> resolve(key, local, remote, winner, origin)
    }
}

private fun combine(key: String, first: String?, second: String?): String {
    val items = listOfNotNull(first, second).flatMap { Json.decodeFromString<List<String>>(it) }.distinct()
    return Json.encodeToString(if (key == CHANNELS) sanitizeChannels(items) else items)
}

// Already paired TVs first see these fields after upgrading, and a new separate-user copy first meets its held copy.
// An untouched value must not erase a configured one.
private fun Field.untouchedDefault(key: String): Boolean = when (key) {
    REMOTE_BUTTONS, REMOTE_OVERRIDES -> value == null
    else -> key in addedDefaults && value == addedDefaults[key]
} && version == Version.first(version.writer)

private val addedDefaults: Map<String, String> = mapOf(
    ALLOW_REMOTE_OVERRIDES to "false",
    STATUS_BAR to Json.encodeToString(StatusSettings.serializer(), StatusSettings()),
    PICKER_RULE to PickerRule.AFTER_30_MIN.name,
    BUILT_IN_PLEX_PLAYER to "false",
    RECENT_PORTRAITS to "false",
    CAN_CHANGE_SETTINGS to "false",
    STREAMING to Json.encodeToString(StreamingSettings.serializer(), StreamingSettings()),
    LOCKED_AREAS to encodeLockedAreas(DEFAULT_LOCKED_AREAS),
    UPDATE_AUTO_INSTALL to "true",
    UPDATE_INTERVAL to UpdateInterval.MINUTES_15.minutes.toString(),
    ORDER to "[]",
    CHANNELS to "[]",
)

private val precedence = compareBy<Field>({ it.version.seen.getValue(it.version.writer) }, { it.version.writer })
