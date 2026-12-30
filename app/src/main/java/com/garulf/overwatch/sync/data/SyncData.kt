package com.garulf.overwatch.sync.data

import com.garulf.overwatch.backup.AppPrefStore
import com.garulf.overwatch.data.LaunchDao
import com.garulf.overwatch.games.ArtworkStore
import com.garulf.overwatch.plex.PlexTvApi
import com.garulf.overwatch.plex.play.PlayDefaultStore
import com.garulf.overwatch.profile.MAX_PROFILES
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.profile.isPinHash
import com.garulf.overwatch.remote.RemoteBindingStore
import com.garulf.overwatch.settings.SecretStore
import com.garulf.overwatch.settings.SettingsStore
import com.garulf.overwatch.settings.SyncSecrets
import com.garulf.overwatch.sync.BINDER_LIMIT
import com.garulf.overwatch.sync.HeldPeople
import com.garulf.overwatch.sync.MAIN_USER
import com.garulf.overwatch.sync.ProtectedFile
import com.garulf.overwatch.update.UpdateStore
import com.garulf.overwatch.watchlater.WatchLaterStore
import com.garulf.overwatch.youtube.api.YouTubeDataApi
import com.garulf.overwatch.youtube.history.RecentVideoStore
import com.garulf.overwatch.youtube.oauth.GoogleAuthApi
import com.garulf.overwatch.youtube.oauth.YouTubeAccount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

internal const val SCHEMA = 3
private val digestPattern = Regex("[0-9a-f]{64}")

internal data class SharedAccess(val label: String, val fingerprint: String) {
    override fun toString() = label
}

internal fun SyncSecrets.sharedAccess() = listOfNotNull(
    plex?.accountToken?.let { SharedAccess("Plex", digest(it)) },
    steamKey?.let { SharedAccess("Steam", digest(it)) },
    gridKey?.let { SharedAccess("SteamGridDB", digest(it)) },
)

private fun Field.validVideoSource(key: String, origin: String) =
    !key.startsWith(RECENT_VIDEOS) || version.writer != origin && version.seen.size == 1 && key == RECENT_VIDEOS + version.writer

internal class SyncData(
    private val settings: SettingsStore,
    private val secrets: SecretStore,
    private val appPrefs: AppPrefStore,
    private val defaults: PlayDefaultStore,
    private val artwork: ArtworkStore,
    private val watchLater: WatchLaterStore,
    private val launches: LaunchDao,
    private val recentVideos: RecentVideoStore,
    private val read: () -> String?,
    private val write: (String) -> Unit,
    private val plex: PlexTvApi? = null,
    private val google: GoogleAuthApi? = null,
    private val youtube: YouTubeDataApi? = null,
    private val remotes: RemoteBindingStore? = null,
    private val updates: UpdateStore? = null,
    private val held: HeldPeople? = null,
) {
    constructor(
        settings: SettingsStore,
        secrets: SecretStore,
        appPrefs: AppPrefStore,
        defaults: PlayDefaultStore,
        artwork: ArtworkStore,
        watchLater: WatchLaterStore,
        launches: LaunchDao,
        recentVideos: RecentVideoStore,
        file: ProtectedFile,
        plex: PlexTvApi? = null,
        google: GoogleAuthApi? = null,
        youtube: YouTubeDataApi? = null,
        remotes: RemoteBindingStore? = null,
        updates: UpdateStore? = null,
        held: HeldPeople? = null,
    ) : this(settings, secrets, appPrefs, defaults, artwork, watchLater, launches, recentVideos, file::read, file::write, plex, google, youtube, remotes, updates, held)

    private val serial = Mutex()
    private val exports = LibraryPages()
    private val personalExports = LibraryPages()
    private val heldReplies = LibraryPages()

    private suspend fun <T> update(block: suspend (Journal) -> T): T = withContext(Dispatchers.IO) {
        serial.withLock {
            val previous = read()
            val journal = previous?.let { Json.decodeFromString<Journal>(it) } ?: Journal()
            val result = block(journal)
            val next = Json.encodeToString(journal)
            if (next != previous) write(next)
            result
        }
    }

    suspend fun export(
        peer: String,
        localIds: Set<String>,
        shareSettings: Boolean,
        managedIds: Set<String> = emptySet(),
        personalOnly: Boolean = false,
    ): String = exportPage(peer, localIds, shareSettings, managedIds, personalOnly).payload

    suspend fun exportPage(
        peer: String,
        localIds: Set<String>,
        shareSettings: Boolean,
        managedIds: Set<String> = emptySet(),
        personalOnly: Boolean = false,
        retryOffset: Int? = null,
    ): SyncPage = update { journal ->
        val local = readProjection(journal, localIds - managedIds)
        val groups = local.groups(localIds, shareSettings, managedIds, personalOnly)
        val send = groups.mapValues { (id, fields) ->
            val values = if (id == SHARED || id in managedIds) fields else {
                val videos = recentVideos.snapshot(ProfileId(id))
                val key = RECENT_VIDEOS + journal.origin
                if (videos.isEmpty() && key !in journal.records[id].orEmpty()) fields
                else fields + (key to Json.encodeToString(videos))
            }
            journal.capture(id, values, local.settings.plexServer?.machineId).filterKeys { key ->
                val record = journal.records.getValue(id).getValue(key)
                !record.suppressed && (record.from == null || record.from == peer)
            } + if (id in managedIds) heldFields(id, peer, journal) else emptyMap<String, Field>()
        }
        if (!personalOnly) held?.retain(managedIds)
        val pages = if (personalOnly) personalExports else exports
        pages.next(peer, SyncPacket(SCHEMA, send, journal.retired, personalOnly), retryOffset)
    }

    private fun heldFields(person: String, peer: String?, journal: Journal): Map<String, Field> =
        held?.fields(person).orEmpty().filter { (key, item) ->
            isPersonalKey(key) && (peer == null || item.from == null || item.from == peer) &&
                grantId(key, item.field.value) !in journal.retired
        }.mapValues { it.value.field }

    private fun personalFields(
        remote: Map<String, Field>,
        machine: String?,
        journal: Journal,
    ): Map<String, Field> = remote.filter { (key, incoming) ->
        if (!isPersonalKey(key) || !incoming.validVideoSource(key, journal.origin)) return@filter false
        if (isDynamicKey(key) && !validDynamic(key, incoming.value, machine)) return@filter false
        verifyField(key, incoming.value)
        !(isGrant(key) && (incoming.value == null || grantId(key, incoming.value) in journal.retired))
    }

    suspend fun holdPersonal(person: String, payload: String): String = update { journal ->
        val people = checkNotNull(held)
        val packet = decode(payload)
        require(packet.personalOnly)
        journal.retired.addAll(packet.retired)
        val current = settings.settingsForSync()
        require(current.profiles.any { it.id.value == person })
        val machine = current.plexServer?.machineId
        val fields = personalFields(packet.groups[OWNER_SEED.id.value].orEmpty(), machine, journal)
        people.merge(person, fields, null, Reconciliation(person, null, journal.origin, SyncPreference.MERGE, null))
        val reply = heldFields(person, null, journal)
        val response = SyncPacket(SCHEMA, mapOf(OWNER_SEED.id.value to reply), journal.retired, true)
        heldReplies.next(person, response).payload.also { require(it.length <= BINDER_LIMIT) }
    }

    suspend fun exportHouse(): String = update { journal ->
        val local = readProjection(journal)
        val values = local.groups(emptySet(), true, emptySet(), false).getValue(SHARED).filterKeys { !isGrant(it) }
        val fields = journal.capture(SHARED, values, local.settings.plexServer?.machineId)
        Json.encodeToString(SyncPacket(SCHEMA, mapOf(SHARED to fields), journal.retired, false)).also {
            require(it.length <= BINDER_LIMIT)
        }
    }

    private suspend fun readProjection(journal: Journal, personalIds: Set<String> = emptySet()): Projection {
        val current = secrets.secretsForSync()
        val retiredIds = current.youtubeAccounts.filterValues { it.refreshToken?.let(::digest) in journal.retired }.keys
        val clearPlex = current.plex?.accountToken?.let(::digest) in journal.retired
        val clean = current.copy(
            youtubeAccounts = current.youtubeAccounts - retiredIds,
            plex = if (clearPlex) null else current.plex,
            plexUsers = if (clearPlex) emptyMap() else current.plexUsers,
            steamKey = current.steamKey?.takeUnless { digest(it) in journal.retired },
            gridKey = current.gridKey?.takeUnless { digest(it) in journal.retired },
        )
        if (clean != current) {
            if (clearPlex) settings.setPlexServer(null)
            secrets.applySync(current, clean)
            retiredIds.forEach { settings.setYouTubeAccountChannels(ProfileId(it), emptyList()) }
        }
        val stored = settings.settingsForSync()
        return Projection(
            stored,
            clean,
            appPrefs.all(),
            defaults.all(),
            artwork.snapshot(personalIds),
            remotes?.snapshot(),
            watchLater.snapshot(stored.profiles.map { it.id }.filter { it.value in personalIds }),
            updates?.prefs?.first(),
            stored.profiles.map { it.id.value }.filter { it in personalIds }
                .associateWith { launches.newest(it, MAX_SYNCED_LAUNCHES) },
        )
    }

    private fun decode(payload: String): SyncPacket {
        require(payload.length <= MAX_PAYLOAD)
        val packet = Json.decodeFromString<SyncPacket>(payload)
        require(packet.schema == SCHEMA && packet.groups.size <= MAX_PROFILES + 1)
        require(packet.retired.size <= 4096 && packet.retired.all(digestPattern::matches))
        packet.groups.forEach { (id, fields) ->
            require(id.length <= 64 && fields.size <= MAX_GROUP_FIELDS)
            fields.forEach { (key, field) ->
                require(key.length <= 600)
                field.version.validate()
            }
        }
        return packet
    }

    fun inspectProfiles(payload: String): List<Profile> {
        val packet = decode(payload)
        if (packet.personalOnly) return emptyList()
        return packet.groups.filterKeys { it != SHARED }.map { (id, fields) -> previewProfile(id, fields) }
    }

    suspend fun receive(
        peer: String,
        payload: String,
        links: Map<String, String>,
        shareSettings: Boolean,
        setup: SyncPreference = SyncPreference.MERGE,
        managedIds: Set<String> = emptySet(),
        personalOnly: Boolean = false,
        firstMeeting: Map<String, SyncPreference> = emptyMap(),
        choice: SyncChoice? = null,
        beforeCommit: () -> Unit = {},
    ): List<SyncConflict> = update { journal ->
        val packet = decode(payload)
        require(packet.personalOnly == personalOnly)
        require(links.values.distinct().size == links.size)
        require(links.all { (id, other) ->
            id.isNotEmpty() && other.isNotEmpty() && ProfileId(id).isOwner == ProfileId(other).isOwner
        })
        if (journal.retired.addAll(packet.retired)) write(Json.encodeToString(journal))
        val local = readProjection(journal, links.keys - managedIds)
        val groups = local.groups(links.keys, shareSettings, managedIds, personalOnly)
        val patch = SyncApply(local, plex, google, youtube)
        val conflicts = mutableListOf<SyncConflict>()
        val names = mutableListOf<ProfileName>()
        for ((id, values) in groups) {
            val remoteId = if (id == SHARED) SHARED else links.getValue(id)
            val sent = packet.groups[remoteId] ?: continue
            val machine = patch.settings.plexServer?.machineId
            val label = local.settings.profiles.firstOrNull { it.id.value == id }?.name
            val people = held
            val separate = id != SHARED && id in managedIds
            val preference = firstMeeting[id] ?: setup
            val reconciliation = Reconciliation(id, label, journal.origin, preference, choice)
            if (separate && people != null) {
                val personal = personalFields(sent, machine, journal)
                people.merge(id, personal, peer, reconciliation)
            }
            val remote = if (separate) sent.filterKeys { !isPersonalKey(it) } else sent
            val fields = journal.capture(id, values, machine)
            val accepted = mutableMapOf<String, Record>()
            val changes = mutableSetOf<String>()
            val beforeGrant = mutableMapOf<String, Field>()
            for ((key, incoming) in remote) {
                if (isDynamicKey(key)) {
                    if (id == SHARED || separate || !validDynamic(key, incoming.value, machine)) continue
                } else if (key !in values) continue
                if (!incoming.validVideoSource(key, journal.origin) || !understood(key, incoming.value)) continue
                verifyField(key, incoming.value)
                if (isGrant(key) && incoming.value == null) continue
                if (isGrant(key) && grantId(key, incoming.value) in journal.retired) continue
                val previous = journal.records[id]?.get(key)
                if (previous?.suppressed == true) continue
                if (key.startsWith(RECENT_VIDEOS) && previous?.version?.includes(incoming.version) == true) continue
                val current = fields[key]
                if (key == NAME) {
                    names += ProfileName(id, checkNotNull(current), incoming, preference)
                    continue
                }
                val merged = if (peer == MAIN_USER && links.isEmpty() && id == SHARED && !isGrant(key)) {
                    incoming
                } else reconciliation.merge(key, current, incoming)
                if (current != null && isGrant(key)) beforeGrant[key] = current
                val changed = current?.value != merged.value
                if (changed) changes += key
                fields[key] = merged
                val source = if (changed && isGrant(key)) peer else previous?.from
                val stored = storedForm(key, merged.value)
                accepted[key] = Record(stored?.let(::digest), merged.version, source, grantId = grantId(key, merged.value))
            }
            patch.apply(id, fields, changes) { key ->
                accepted.remove(key)
                reconciliation.rejected(key, beforeGrant.getValue(key), remote.getValue(key))
            }
            conflicts += reconciliation.conflicts
            journal.records.getOrPut(id) { mutableMapOf() }.putAll(accepted)
        }
        val resolved = mergeNames(local.settings.profiles, names, journal.origin, choice, conflicts)
        patch.applyNames(resolved)
        for ((id, field) in resolved) {
            journal.records.getValue(id)[NAME] = Record(digest(requireNotNull(field.value)), field.version)
        }
        beforeCommit()
        commit(patch, beforeCommit)
        conflicts
    }

    private fun Journal.capture(
        group: String,
        values: Map<String, String?>,
        machine: String?,
    ): MutableMap<String, Field> {
        val fields = mutableMapOf<String, Field>()
        records[group]?.keys?.removeAll { it.startsWith(LAUNCH) && it !in values }
        val keys = values.keys + records[group].orEmpty().keys.filter { ORDER in values && validDynamic(it, null, machine) }
        for (key in keys) {
            val value = values[key]
            if (isLibraryKey(key) && !validDynamic(key, value, machine)) continue
            val record = observe(group, key, value)
            fields[key] = Field(value, record.version)
        }
        return fields
    }

    private suspend fun commit(patch: SyncApply, beforeCommit: () -> Unit) {
        val before = patch.local
        val updated = patch.settings
        val disconnectPlex = before.settings.plexServer != null && before.secrets.plex != patch.secrets.plex
        if (disconnectPlex) settings.applySync(before.settings, before.settings.copy(plexServer = null), beforeCommit)
        secrets.applySync(before.secrets, patch.secrets)
        settings.applySync(if (disconnectPlex) before.settings.copy(plexServer = null) else before.settings, updated, beforeCommit)
        if (before.remotes != null && before.remotes != patch.remotes) {
            remotes?.applySync(before.remotes, patch.remotes)
        }
        val updatesBefore = before.updates
        val updatesAfter = patch.updates
        if (updatesBefore != null && updatesAfter != null && updatesBefore != updatesAfter) {
            updates?.applySync(updatesBefore, updatesAfter)
        }
        for ((id, changes) in patch.watchLater) {
            check(settings.settingsForSync().profiles.any { it.id.value == id })
            beforeCommit()
            watchLater.applySync(ProfileId(id), before.watchLater.getValue(id), changes)
        }
        for ((id, sources) in patch.recentVideos) {
            check(settings.settingsForSync().profiles.any { it.id.value == id })
            beforeCommit()
            recentVideos.receive(ProfileId(id), sources)
        }
        for ((id, times) in patch.launches) {
            check(settings.settingsForSync().profiles.any { it.id.value == id })
            beforeCommit()
            for ((item, at) in times) launches.recordLaunchElsewhere(id, item, at)
        }
        for ((id, prefs) in patch.apps) {
            val expected = before.apps.filter { it.profileId == id }
            if (appPrefs.all().filter { it.profileId == id } == expected) appPrefs.replaceProfile(id, prefs)
        }
        for ((id, rows) in patch.defaults) {
            val expected = before.defaults.filter { it.profileId == id }
            if (defaults.all().filter { it.profileId == id } == expected) defaults.replaceProfile(id, rows)
        }
        for ((id, changes) in patch.artwork) {
            check(settings.settingsForSync().profiles.any { it.id.value == id })
            beforeCommit()
            artwork.applySync(ProfileId(id), before.artwork.getValue(id), changes)
        }
    }

    suspend fun forgetLibrary(id: ProfileId) = update { journal ->
        watchLater.forget(id)
        recentVideos.forget(id)
        artwork.forget(id)
        journal.records[id.value]?.keys?.removeAll(::isLibraryKey)
        held?.forgetPerson(id.value)
        heldReplies.forget(id.value)
    }

    suspend fun rehashPin(id: ProfileId, previous: String, hash: String) = update { journal ->
        require(isPinHash(hash))
        var replaced = false
        settings.updateProfiles { people ->
            people.map { profile ->
                if (profile.id == id && profile.pinHash == previous) {
                    replaced = true
                    profile.copy(pinHash = hash)
                } else profile
            }
        }
        if (replaced) {
            val record = journal.observe(id.value, PIN, previous)
            journal.records.getValue(id.value)[PIN] = record.copy(hash = digest(hash))
        }
    }

    suspend fun signOutYouTube(id: String, everywhere: Boolean, expected: YouTubeAccount? = null): String? = update { journal ->
        val current = secrets.secretsForSync()
        if (expected != null && current.youtubeAccounts[id] != expected) return@update null
        val token = current.youtubeAccounts[id]?.refreshToken
        val record = journal.observe(id, YOUTUBE, null)
        journal.records.getValue(id)[YOUTUBE] = record.copy(suppressed = !everywhere)
        if (token != null && everywhere) journal.retired.add(digest(token))
        write(Json.encodeToString(journal))
        secrets.applySync(current, current.copy(youtubeAccounts = current.youtubeAccounts - id))
        settings.setYouTubeAccountChannels(ProfileId(id), emptyList())
        token.takeIf { everywhere }
    }

    suspend fun removeEverywhere(access: SharedAccess) = update { journal ->
        check(access in secrets.secretsForSync().sharedAccess())
        journal.retired.add(access.fingerprint)
        write(Json.encodeToString(journal))
        readProjection(journal)
        Unit
    }

    suspend fun forget(peer: String) = update { journal ->
        exports.forget(peer)
        personalExports.forget(peer)
        held?.forget(peer)
        journal.records.values.forEach { records ->
            records.entries.forEach { (key, record) ->
                if (record.from == peer) records[key] = record.copy(from = "")
            }
        }
    }
}
