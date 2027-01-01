package com.garulf.overwatch.sync.data

import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerRule
import com.garulf.overwatch.settings.decodeLockedAreas
import com.garulf.overwatch.settings.encodeLockedAreas
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.status.StatusSettings
import com.garulf.overwatch.stream.StreamingSettings
import com.garulf.overwatch.update.UpdateInterval
import com.garulf.overwatch.watchlater.SavedTitle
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

/** The setup TV breaks ties only for ordinary settings that have never shared a version. */
internal fun reconcile(
    key: String,
    local: Field,
    remote: Field,
    setup: SyncPreference = SyncPreference.MERGE,
): Field? {
    if (key.startsWith(LAUNCH)) return latestLaunch(local, remote)
    if (local.version.includes(remote.version)) return local
    if (remote.version.includes(local.version)) {
        return remote.takeUnless { weakensLock(key, local.value, remote.value) }
    }
    val sharedHistory = local.version.seen.keys.any { it in remote.version.seen }
    // Unlike settings, a slot can first arrive on a later page, after setup and review have ended.
    val artwork = key.startsWith(ARTWORK)
    val first = when {
        !artwork && !sharedHistory && setup == SyncPreference.LOCAL -> local
        !artwork && !sharedHistory && setup == SyncPreference.REMOTE -> remote
        else -> maxOf(local, remote, precedence)
    }
    val second = if (first === local) remote else local
    val joined = first.version.join(second.version)
    val value = when {
        artwork || local.value == remote.value -> first.value
        isGrant(key) -> when {
            local.value == null -> remote.value
            remote.value == null -> local.value
            else -> return null
        }
        key == PIN -> when {
            !sharedHistory && local.value == null -> remote.value
            !sharedHistory && remote.value == null -> local.value
            else -> return null
        }
        key == LOCKED_AREAS -> encodeLockedAreas(decodeLockedAreas(local.value) + decodeLockedAreas(remote.value))
        key == CAN_CHANGE_SETTINGS || key == CAN_VIEW_CAMERAS || key == CAN_WATCH_LIVE -> return null
        key.startsWith(WATCH_LATER) -> concurrentSave(local.value, remote.value)
        key.startsWith(APP) && (local.value == HIDDEN || remote.value == HIDDEN) -> HIDDEN
        local.untouchedDefault(key) -> remote.value
        remote.untouchedDefault(key) -> local.value
        key == ORDER || (key == CHANNELS && !sharedHistory) -> combine(key, first.value, second.value)
        !sharedHistory && setup != SyncPreference.MERGE -> first.value
        else -> return null
    }
    return Field(value, joined)
}

// Only concurrent edits get here. A deliberate re-add after seeing a removal wins by version.
private fun concurrentSave(local: String?, remote: String?): String? {
    if (local == null || remote == null) return null
    return maxOf(local, remote, compareBy<String> { Json.decodeFromString<SavedTitle>(it).savedAt }.thenBy { it })
}

private fun latestLaunch(local: Field, remote: Field): Field {
    val latest = maxOf(local, remote, launchOrder)
    val other = if (latest === local) remote else local
    return latest.copy(version = latest.version.join(other.version))
}

internal class Reconciliation(
    private val group: String,
    private val name: String?,
    private val origin: String,
    private val setup: SyncPreference,
    private val choice: SyncChoice?,
) {
    val conflicts = mutableListOf<SyncConflict>()

    fun merge(key: String, local: Field?, remote: Field): Field {
        if (local == null) return remote
        val automatic = reconcile(key, local, remote, setup)
        val targeted = choice?.takeIf { it.conflict.group == group && it.conflict.key == key }
        if (automatic != null && targeted?.conflict?.needsSignIn != true) return automatic
        val review = conflict(group, name, key, local, remote)
        if (targeted != null && targeted.conflict.revision == review.revision) {
            val chosen = if (targeted.keepHere) local else remote
            return Field(chosen.value, local.version.join(remote.version).next(origin))
        }
        if (automatic != null) return automatic
        conflicts += review
        return local
    }

    fun rejected(key: String, local: Field, remote: Field) {
        conflicts += conflict(group, name, key, local, remote, needsSignIn = true)
    }
}

private fun combine(key: String, first: String?, second: String?): String {
    val items = listOfNotNull(first, second).flatMap { Json.decodeFromString<List<String>>(it) }.distinct()
    return Json.encodeToString(if (key == CHANNELS) sanitizeChannels(items) else items)
}

private val Field.initial get() = version == Version.first(version.writer)

private fun Field.untouchedDefault(key: String): Boolean = when (key) {
    REMOTE_BUTTONS, REMOTE_OVERRIDES, LOCATION, HOST, STEAM_ID -> value == null
    SOUNDS, NAVIGATION, TOASTS -> value == "true"
    else -> if (key.startsWith(NOTICE)) value == "true" else key in defaults && value == defaults[key]
} && initial

private val defaults: Map<String, String> = mapOf(
    ALLOW_REMOTE_OVERRIDES to "false",
    STATUS_BAR to Json.encodeToString(StatusSettings.serializer(), StatusSettings()),
    PICKER_RULE to PickerRule.AFTER_30_MIN.name,
    BUILT_IN_PLEX_PLAYER to "false",
    LIVE_TV to "false",
    LIVE_FREE to "true",
    LIVE_TUNER to "true",
    LIVE_CHANGE_ON_REST to "false",
    RECENT_PORTRAITS to "false",
    NAME to OWNER_SEED.name,
    ACCENT to OWNER_SEED.accent.name,
    AVATAR to OWNER_SEED.avatar.name,
    APPS_ORDER to AppOrder.A_TO_Z.name,
    STREAMING to Json.encodeToString(StreamingSettings.serializer(), StreamingSettings()),
    UPDATE_AUTO_INSTALL to "true",
    UPDATE_INTERVAL to UpdateInterval.MINUTES_15.minutes.toString(),
    ORDER to "[]",
    CHANNELS to "[]",
)

private val precedence = compareBy<Field>({ it.version.seen.getValue(it.version.writer) }, { it.version.writer })
private val launchOrder = compareBy<Field> { it.value?.toLongOrNull() ?: 0L }.then(precedence)
