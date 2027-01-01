package com.garulf.overwatch.sync.data

import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.PlayDefaultEntity
import com.garulf.overwatch.games.ArtworkSlot
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.plex.PlexProfileTokens
import com.garulf.overwatch.plex.PlexTvApi
import com.garulf.overwatch.plex.ownedServers
import com.garulf.overwatch.plex.serverAccessToken
import com.garulf.overwatch.plex.toServerConfig
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.NameCheck
import com.garulf.overwatch.profile.PickerRule
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.checkName
import com.garulf.overwatch.remote.Binding
import com.garulf.overwatch.remote.RemoteBindings
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.PlexSecrets
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.settings.decodeLockedAreas
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.update.UpdateInterval
import com.garulf.overwatch.update.UpdatePrefs
import com.garulf.overwatch.watchlater.SavedTitle
import com.garulf.overwatch.youtube.api.YouTubeDataApi
import com.garulf.overwatch.youtube.history.RecentVideo
import com.garulf.overwatch.youtube.history.decodeRecentVideos
import com.garulf.overwatch.youtube.oauth.GoogleAuthApi
import com.garulf.overwatch.youtube.oauth.TokenRefresh
import java.io.IOException
import kotlinx.serialization.json.Json

internal class SyncApply(
    val local: Projection,
    private val plex: PlexTvApi?,
    private val google: GoogleAuthApi?,
    private val youtube: YouTubeDataApi?,
) {
    var settings = local.settings
        private set
    var secrets = local.secrets
        private set
    var remotes = local.remotes ?: RemoteBindings()
        private set
    var updates: UpdatePrefs? = local.updates
        private set
    val watchLater = mutableMapOf<String, MutableMap<String, SavedTitle?>>()
    val recentVideos = mutableMapOf<String, MutableMap<String, List<RecentVideo>>>()
    val launches = mutableMapOf<String, MutableMap<String, Long>>()
    val apps = mutableMapOf<String, List<AppPref>>()
    val defaults = mutableMapOf<String, List<PlayDefaultEntity>>()
    val artwork = mutableMapOf<String, MutableMap<ArtworkSlot, String?>>()

    private fun applyShared(key: String, value: String?) {
        when (key) {
            UPDATE_AUTO_INSTALL -> updates = updates?.copy(autoInstall = value.toBoolean())
            UPDATE_INTERVAL -> updates = updates?.copy(interval = UpdateInterval.entries.first { it.minutes.toString() == value })
        }
        settings = when {
            key == LOCATION -> settings.copy(location = value?.let { Json.decodeFromString<GeoLocation>(it) })
            key == UNIT -> settings.copy(unit = TemperatureUnit.valueOf(requireNotNull(value)))
            key == APPS_ORDER -> settings.copy(appsOrder = AppOrder.valueOf(requireNotNull(value)))
            key == SOUNDS -> settings.copy(uiSounds = value.toBoolean())
            key == NAVIGATION -> settings.copy(navigationSounds = value.toBoolean())
            key == TOASTS -> settings.copy(showToasts = value.toBoolean())
            key == HOST -> settings.copy(gameHost = value?.let { GameHostConfig(it) })
            key == STATUS_BAR -> settings.copy(statusBar = decodeStatusBar(requireNotNull(value)))
            key == PICKER_RULE -> settings.copy(pickerRule = PickerRule.valueOf(requireNotNull(value)))
            key == BUILT_IN_PLEX_PLAYER -> settings.copy(builtInPlexPlayer = value.toBoolean())
            key == LIVE_TV -> settings.copy(liveTv = value.toBoolean())
            key == LIVE_FREE -> settings.copy(liveFree = value.toBoolean())
            key == LIVE_TUNER -> settings.copy(liveTuner = value.toBoolean())
            key == LIVE_CHANGE_ON_REST -> settings.copy(liveChangeOnRest = value.toBoolean())
            key == RECENT_PORTRAITS -> settings.copy(recentPortraits = value.toBoolean())
            key == STREAMING -> settings.copy(streaming = decodeStreaming(requireNotNull(value)))
            key == LOCKED_AREAS -> settings.copy(locks = settings.locks.copy(locked = decodeLockedAreas(value)))
            key.startsWith(NOTICE) -> {
                val family = NoticeFamily.valueOf(key.removePrefix(NOTICE))
                val current = settings.noticeFamilies
                settings.copy(noticeFamilies = if (value.toBoolean()) current + family else current - family)
            }
            else -> settings
        }
    }

    private fun editPerson(id: String, transform: (Profile) -> Profile) {
        settings = settings.copy(profiles = settings.profiles.map { if (it.id.value == id) transform(it) else it })
    }

    private fun updatePerson(id: String, key: String, value: String?) {
        when (key) {
            AVATAR -> editPerson(id) { it.copy(avatar = AvatarArt.valueOf(requireNotNull(value))) }
            ACCENT -> editPerson(id) { it.copy(accent = AccentColor.valueOf(requireNotNull(value))) }
            PIN -> editPerson(id) { it.copy(pinHash = value) }
            STEAM_ID -> settings = settings.copy(steamIds = settings.steamIds.setOrRemove(id, value))
            CHANNELS -> {
                val list = Json.decodeFromString<List<String>>(requireNotNull(value))
                settings = settings.copy(youtubeChannels = settings.youtubeChannels.setOrRemove(id, list.ifEmpty { null }))
            }
            CAN_CHANGE_SETTINGS -> {
                val allowed = settings.locks.allowed
                val person = ProfileId(id)
                val updated = if (value.toBoolean()) allowed + person else allowed - person
                settings = settings.copy(locks = settings.locks.copy(allowed = updated))
            }
            CAN_VIEW_CAMERAS -> {
                val viewers = settings.locks.cameraViewers
                val person = ProfileId(id)
                val updated = if (value.toBoolean()) viewers + person else viewers - person
                settings = settings.copy(locks = settings.locks.copy(cameraViewers = updated))
            }
            CAN_WATCH_LIVE -> {
                val viewers = settings.locks.liveViewers
                val person = ProfileId(id)
                val updated = if (value.toBoolean()) viewers + person else viewers - person
                settings = settings.copy(locks = settings.locks.copy(liveViewers = updated))
            }
        }
    }

    suspend fun apply(
        group: String,
        fields: Map<String, Field>,
        changed: Set<String>,
        reject: (String) -> Unit,
    ) {
        for (key in changed) {
            val value = fields.getValue(key).value
            when {
                key == REMOTE_BUTTONS || key == REMOTE_OVERRIDES -> {
                    val bindings = value?.let { Json.decodeFromString<List<Binding>>(it) }.orEmpty()
                    remotes = if (group == SHARED) remotes.copy(owner = bindings) else remotes.withPersonal(group, bindings)
                }
                key == ALLOW_REMOTE_OVERRIDES -> remotes = remotes.copy(allowOverrides = value.toBoolean())
                isGrant(key) -> {
                    val accepted = try {
                        value != null && installGrant(group, key, value)
                    } catch (_: IOException) {
                        false
                    }
                    if (!accepted) reject(key)
                }
                group == SHARED -> applyShared(key, value)
                key.startsWith(WATCH_LATER) -> {
                    val changes = watchLater.getOrPut(group) { mutableMapOf() }
                    changes[key.removePrefix(WATCH_LATER)] = value?.let { Json.decodeFromString<SavedTitle>(it) }
                }
                key.startsWith(RECENT_VIDEOS) -> {
                    val sources = recentVideos.getOrPut(group) { mutableMapOf() }
                    sources[key.removePrefix(RECENT_VIDEOS)] = decodeRecentVideos(requireNotNull(value))
                }
                key.startsWith(LAUNCH) ->
                    launches.getOrPut(group) { mutableMapOf() }[key.substringAfterLast("/")] = requireNotNull(value).toLong()
                key.startsWith(ARTWORK) -> {
                    val slot = requireNotNull(ArtworkSlot.parse(key.removePrefix(ARTWORK)))
                    artwork.getOrPut(group) { mutableMapOf() }[slot] = value
                }
                else -> updatePerson(group, key, value)
            }
        }
        if (changed.any { it.startsWith(APP) || it == ORDER }) {
            apps[group] = mergeAppPrefs(group, fields)
        }
        if (changed.any { it.startsWith(DEFAULT) }) {
            val rows = local.defaults.filter { it.profileId == group }.associateBy { it.itemKey }.toMutableMap()
            for (key in changed.filter { it.startsWith(DEFAULT) }) {
                if (!validDynamic(key, fields.getValue(key).value, settings.plexServer?.machineId)) continue
                val item = key.substringAfterLast("/")
                val option = fields.getValue(key).value
                if (option == null) rows.remove(item) else rows[item] = PlayDefaultEntity(group, item, option)
            }
            defaults[group] = rows.values.toList()
        }
    }

    fun applyNames(resolved: Map<String, Field>) {
        val profiles = settings.profiles.map { person ->
            val name = resolved[person.id.value]?.value
            if (name == null || name == person.name) person else person.copy(name = name)
        }
        require(profiles.all { person ->
            checkName(person.name, profiles.filterNot { it.id == person.id }) is NameCheck.Ok
        })
        settings = settings.copy(profiles = profiles)
    }

    private suspend fun installGrant(group: String, key: String, value: String): Boolean {
        when (key) {
            STEAM -> secrets = secrets.copy(steamKey = value)
            GRID -> secrets = secrets.copy(gridKey = value)
            PLEX -> return applyPlex(Json.decodeFromString(value))
            PLEX_USER -> return applyPlexUser(group, Json.decodeFromString(value))
            YOUTUBE -> return applyYouTube(group, Json.decodeFromString(value))
        }
        return true
    }

    private suspend fun applyPlex(grant: PlexGrant): Boolean {
        val api = plex ?: return false
        // Resolve server addresses and server credentials directly with Plex.
        val server = ownedServers(api.resources(grant.account)).singleOrNull { it.clientIdentifier == grant.machine }
            ?: return false
        val token = server.accessToken?.takeIf(String::isNotBlank) ?: return false
        val config = server.toServerConfig(null)
        if (config.connections.isEmpty()) return false
        secrets = secrets.copy(
            plex = PlexSecrets(grant.account, token),
            plexUsers = secrets.plexUsers.mapValues { it.value.copy(serverToken = null) },
        )
        settings = settings.copy(plexServer = config)
        return true
    }

    private suspend fun applyPlexUser(id: String, grant: HomeGrant): Boolean {
        val api = plex ?: return false
        val account = secrets.plex ?: return false
        if (settings.plexServer?.machineId != grant.machine) return false
        val user = api.homeUsers(account.accountToken).singleOrNull { it.uuid == grant.link.uuid } ?: return false
        if (user.id != grant.link.id || user.admin != grant.link.admin) return false
        val tokens = if (user.admin) null else {
            val token = grant.token ?: return false
            val serverToken = serverAccessToken(api.resources(token), grant.machine) ?: return false
            PlexProfileTokens(user.uuid, token, serverToken)
        }
        secrets = secrets.copy(plexUsers = secrets.plexUsers.setOrRemove(id, tokens))
        editPerson(id) { it.copy(plexUser = grant.link) }
        return true
    }

    private suspend fun applyYouTube(id: String, grant: YouTubeGrant): Boolean {
        val auth = google ?: return false
        if (secrets.youtubeClient != grant.client && secrets.youtubeAccounts.keys.any { it != id }) return false
        val token = grant.account.refreshToken ?: return false
        if (secrets.youtubeAccounts[id]?.refreshToken != token || secrets.youtubeClient != grant.client) {
            val result = auth.refresh(grant.client, token) as? TokenRefresh.Ok ?: return false
            if (youtube != null && grant.account.accountTitle != null &&
                youtube.myChannelTitle(result.grant.accessToken) != grant.account.accountTitle) return false
        }
        secrets = secrets.copy(
            youtubeClient = grant.client,
            youtubeAccounts = secrets.youtubeAccounts + (id to grant.account.copy(lastSyncAt = null)),
        )
        settings = settings.copy(youtubeAccountChannels = settings.youtubeAccountChannels.setOrRemove(id, grant.channels.ifEmpty { null }))
        return true
    }
}

internal fun mergeAppPrefs(id: String, fields: Map<String, Field>): List<AppPref> {
    val states = fields.filterKeys { it.startsWith(APP) }.mapKeys { it.key.removePrefix(APP) }
    val pinned = states.filterValues { it.value == PINNED }.keys
    val order = fields[ORDER]?.value?.let { Json.decodeFromString<List<String>>(it) }.orEmpty().filter { it in pinned }.distinct()
    val result = (order + (pinned - order.toSet()).sorted()).mapIndexed { index, pkg ->
        AppPref(id, pkg, pinned = true, hidden = false, pinOrder = index)
    }
    return result + states.filterValues { it.value == HIDDEN }.keys.sorted().map { pkg ->
        AppPref(id, pkg, pinned = false, hidden = true, pinOrder = 0)
    }
}

private fun <T> Map<String, T>.setOrRemove(id: String, value: T?) = if (value == null) this - id else this + (id to value)
