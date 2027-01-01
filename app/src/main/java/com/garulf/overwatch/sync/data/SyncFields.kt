package com.garulf.overwatch.sync.data

import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.data.PlayDefaultEntity
import com.garulf.overwatch.games.ArtworkSlot
import com.garulf.overwatch.games.play.GameOption
import com.garulf.overwatch.games.validArtworkUrl
import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.plex.play.PlayOption
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.MAX_NAME_LENGTH
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerRule
import com.garulf.overwatch.profile.PlexUserLink
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.profile.isPinHash
import com.garulf.overwatch.remote.Binding
import com.garulf.overwatch.remote.RemoteBindings
import com.garulf.overwatch.remote.validateBindings
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.SyncSecrets
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.settings.decodeLockedAreas
import com.garulf.overwatch.settings.encodeLockedAreas
import com.garulf.overwatch.settings.ui.gamingPcAddressError
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.status.StatusSettings
import com.garulf.overwatch.status.SystemItem
import com.garulf.overwatch.status.Visibility
import com.garulf.overwatch.steam.parseSteamApiKey
import com.garulf.overwatch.steam.parseSteamId
import com.garulf.overwatch.stream.StreamingSettings
import com.garulf.overwatch.update.UpdateInterval
import com.garulf.overwatch.update.UpdatePrefs
import com.garulf.overwatch.watchlater.SavedTitle
import com.garulf.overwatch.watchlater.validWatchKey
import com.garulf.overwatch.youtube.history.decodeRecentVideos
import com.garulf.overwatch.youtube.sanitizeChannels
import com.garulf.overwatch.youtube.oauth.GoogleOAuthClient
import com.garulf.overwatch.youtube.oauth.YouTubeAccount
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal const val WATCH_LATER = "watchLater/"
internal const val RECENT_VIDEOS = "recentYoutube/"
internal const val LAUNCH = "launch/"
internal const val MAX_SYNCED_LAUNCHES = 200
private const val LATEST_TIME = 253402300799999L
internal const val SHARED = ""
internal const val NAME = "name"
internal const val AVATAR = "avatar"
internal const val ACCENT = "accent"
internal const val LOCATION = "location"
internal const val UNIT = "unit"
internal const val APPS_ORDER = "appsOrder"
internal const val SOUNDS = "sounds"
internal const val NAVIGATION = "navigation"
internal const val TOASTS = "toasts"
internal const val NOTICE = "notice/"
internal const val HOST = "host"
internal const val STEAM_ID = "steamId"
internal const val CHANNELS = "channels"
internal const val ORDER = "order"
internal const val ARTWORK = "artwork/"
internal const val REMOTE_BUTTONS = "remoteButtons"
internal const val ALLOW_REMOTE_OVERRIDES = "allowRemoteOverrides"
internal const val REMOTE_OVERRIDES = "remoteOverrides"
internal const val STATUS_BAR = "statusBar"
internal const val PICKER_RULE = "pickerRule"
internal const val BUILT_IN_PLEX_PLAYER = "builtInPlexPlayer"
internal const val RECENT_PORTRAITS = "recentPortraits"
internal const val STREAMING = "streaming"
internal const val LOCKED_AREAS = "lockedAreas"
internal const val CAN_CHANGE_SETTINGS = "canChangeSettings"
internal const val CAN_VIEW_CAMERAS = "canViewCameras"
internal const val CAN_WATCH_LIVE = "canWatchLive"
internal const val LIVE_TV = "liveTv"
internal const val LIVE_FREE = "liveFree"
internal const val LIVE_TUNER = "liveTuner"
internal const val LIVE_CHANGE_ON_REST = "liveChangeOnRest"
internal const val UPDATE_AUTO_INSTALL = "autoInstall"
internal const val UPDATE_INTERVAL = "updateInterval"

internal val SYNCED_SETTINGS: Set<String> = setOf(
    "location", "unit", "appsOrder", "plexServer", "steamIds", "gameHost", "youtubeChannels", "profiles", "pickerRule",
    "uiSounds", "navigationSounds", "youtubeAccountChannels", "showToasts", "noticeFamilies", "statusBar",
    "builtInPlexPlayer", "liveTv", "liveFree", "liveTuner", "liveChangeOnRest", "recentPortraits", "locks", "streaming",
)
internal val PER_TV_SETTINGS: Set<String> = setOf("display", "lowEffects")
internal val SYNCED_UPDATE_PREFS: Set<String> = setOf("autoInstall", "interval")
internal val PER_TV_UPDATE_PREFS: Set<String> = setOf("channel")

private val packageId = Regex("[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)*")
private val hostAppId = Regex("[\\p{L}\\p{N}]+(?:-[\\p{L}\\p{N}]+)*(?::[0-9]+)?")
private val videoSource = Regex("recentYoutube/[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}")
private val videoId = Regex("[A-Za-z0-9_-]{11}")
private val enumName = Regex("[A-Z][A-Z0-9_]{0,63}")
private val lenient = Json { ignoreUnknownKeys = true }

private val personalKeys = setOf(STEAM_ID, CHANNELS, ORDER, PLEX_USER, YOUTUBE)
internal fun isLibraryKey(key: String) = key.startsWith(ARTWORK) || key.startsWith(WATCH_LATER) ||
    key.startsWith(LAUNCH) || key.startsWith(RECENT_VIDEOS)
internal fun isDynamicKey(key: String) = key.startsWith(APP) || key.startsWith(DEFAULT) || isLibraryKey(key)
internal fun isPersonalKey(key: String): Boolean = key in personalKeys || isDynamicKey(key)

@Serializable
internal class PlexGrant(val machine: String, val account: String)

@Serializable
internal class HomeGrant(val machine: String, val link: PlexUserLink, val token: String?)

@Serializable
internal class YouTubeGrant(
    val client: GoogleOAuthClient,
    val account: YouTubeAccount,
    val channels: List<String>,
)

internal class Projection(
    val settings: LauncherSettings,
    val secrets: SyncSecrets,
    val apps: List<AppPref>,
    val defaults: List<PlayDefaultEntity>,
    val artwork: Map<String, Map<ArtworkSlot, String>>,
    val remotes: RemoteBindings?,
    val watchLater: Map<String, Map<String, SavedTitle>>,
    val updates: UpdatePrefs? = null,
    val launches: Map<String, List<LaunchStat>> = emptyMap(),
) {
    fun groups(
        ids: Set<String>,
        shareSettings: Boolean,
        managedIds: Set<String>,
        personalOnly: Boolean,
    ): Map<String, Map<String, String?>> = buildMap {
        if (personalOnly) require(ids == setOf(OWNER_SEED.id.value) && managedIds.isEmpty())
        if (shareSettings || personalOnly) put(SHARED, sharedFields(personalOnly))
        for (person in settings.profiles) {
            val id = person.id.value
            if (id !in ids) continue
            put(id, buildMap {
                if (!personalOnly) {
                    put(NAME, person.name)
                    put(ACCENT, person.accent.name)
                    put(AVATAR, person.avatar.name)
                    put(PIN, person.pinHash)
                    if (!person.id.isOwner) {
                        put(CAN_CHANGE_SETTINGS, (person.id in settings.locks.allowed).toString())
                        put(CAN_VIEW_CAMERAS, (person.id in settings.locks.cameraViewers).toString())
                        put(CAN_WATCH_LIVE, (person.id in settings.locks.liveViewers).toString())
                    }
                    if (!person.id.isOwner && remotes != null) {
                        put(REMOTE_OVERRIDES, encodeBindings(remotes.overrides[id].orEmpty()))
                    }
                }
                if (id in managedIds) return@buildMap
                put(STEAM_ID, settings.steamIds[id])
                put(CHANNELS, Json.encodeToString(settings.youtubeChannels[id].orEmpty()))
                putAll(appFields(id))
                for ((slot, url) in artwork[id].orEmpty()) put(ARTWORK + slot.key, url)
                for ((key, title) in watchLater[id].orEmpty()) {
                    put(WATCH_LATER + key, Json.encodeToString(title))
                }
                for (launch in launches[id].orEmpty()) {
                    val key = launchField(launch.itemKey, settings.plexServer?.machineId) ?: continue
                    put(key, launch.lastLaunchedAt.toString())
                }
                for (row in defaults) {
                    if (row.profileId != id) continue
                    val key = defaultField(row.itemKey, settings.plexServer?.machineId) ?: continue
                    put(key, row.option)
                }
                put(PLEX_USER, homeGrant(person))
                put(YOUTUBE, youtubeGrant(id))
            })
        }
    }

    private fun sharedFields(personalOnly: Boolean) = buildMap {
        val server = settings.plexServer
        val account = secrets.plex
        put(PLEX, if (server != null && account != null) Json.encodeToString(PlexGrant(server.machineId, account.accountToken)) else null)
        put(STEAM, secrets.steamKey)
        put(GRID, secrets.gridKey)
        if (!personalOnly) {
            put(LOCATION, settings.location?.let { Json.encodeToString(it) })
            put(UNIT, settings.unit.name)
            put(APPS_ORDER, settings.appsOrder.name)
            put(SOUNDS, settings.uiSounds.toString())
            put(NAVIGATION, settings.navigationSounds.toString())
            put(TOASTS, settings.showToasts.toString())
            put(HOST, settings.gameHost?.address)
            if (remotes != null) {
                put(REMOTE_BUTTONS, encodeBindings(remotes.owner))
                put(ALLOW_REMOTE_OVERRIDES, remotes.allowOverrides.toString())
            }
            NoticeFamily.entries.forEach { put(NOTICE + it.name, (it in settings.noticeFamilies).toString()) }
            put(STATUS_BAR, Json.encodeToString(StatusSettings.serializer(), settings.statusBar))
            put(PICKER_RULE, settings.pickerRule.name)
            put(BUILT_IN_PLEX_PLAYER, settings.builtInPlexPlayer.toString())
            put(LIVE_TV, settings.liveTv.toString())
            put(LIVE_FREE, settings.liveFree.toString())
            put(LIVE_TUNER, settings.liveTuner.toString())
            put(LIVE_CHANGE_ON_REST, settings.liveChangeOnRest.toString())
            put(RECENT_PORTRAITS, settings.recentPortraits.toString())
            put(STREAMING, Json.encodeToString(StreamingSettings.serializer(), settings.streaming))
            put(LOCKED_AREAS, encodeLockedAreas(settings.locks.locked))
            if (updates != null) {
                put(UPDATE_AUTO_INSTALL, updates.autoInstall.toString())
                put(UPDATE_INTERVAL, updates.interval.minutes.toString())
            }
        }
    }

    private fun homeGrant(person: Profile): String? {
        val machine = settings.plexServer?.machineId ?: return null
        val link = person.plexUser ?: return null
        val token = if (link.admin) null else secrets.plexUsers[person.id.value]?.takeIf { it.userUuid == link.uuid }?.userToken ?: return null
        return Json.encodeToString(HomeGrant(machine, link, token))
    }

    private fun youtubeGrant(id: String): String? {
        val client = secrets.youtubeClient ?: return null
        val account = secrets.youtubeAccounts[id]?.takeIf { it.refreshToken != null } ?: return null
        return Json.encodeToString(YouTubeGrant(client, account.copy(lastSyncAt = null), settings.youtubeAccountChannels[id].orEmpty()))
    }

    private fun appFields(id: String) = buildMap {
        val rows = apps.filter { it.profileId == id }
        for (row in rows) {
            if (row.hidden || row.pinned) put(APP + row.packageName, if (row.hidden) HIDDEN else PINNED)
        }
        put(ORDER, Json.encodeToString(rows.filter { it.pinned && !it.hidden }.sortedBy { it.pinOrder }.map { it.packageName }))
    }
}

private fun encodeBindings(bindings: List<Binding>): String? =
    bindings.takeIf { it.isNotEmpty() }?.let { Json.encodeToString(it) }

internal fun defaultField(item: String, machine: String?): String? = when {
    item.startsWith("plex:") -> machine?.let { DEFAULT + it + "/" + item }
    item.startsWith("steam:") || item.startsWith("hostapp:") -> DEFAULT + item
    else -> null
}

internal fun launchField(item: String, machine: String?): String? =
    if (item.startsWith("plex:")) machine?.let { "$LAUNCH$it/$item" } else LAUNCH + item

/** Without a value the key is invalid: a TV that lost its launch times must not clear them on the others. */
private fun validLaunch(key: String, value: String?, machine: String?): Boolean {
    val item = key.substringAfterLast("/")
    if (launchField(item, machine) != key) return false
    val at = value?.toLongOrNull() ?: return false
    if (at !in 1..LATEST_TIME || at.toString() != value) return false
    val id = item.substringAfter(':', "")
    return when (item.substringBefore(':')) {
        "plex" -> id.length in 1..19 && id.all { it in '0'..'9' }
        "youtube" -> videoId.matches(id)
        else -> validArtworkItem(item)
    }
}

private fun validArtworkItem(item: String): Boolean {
    if (item.length !in 1..512) return false
    val id = item.substringAfter(':', "")
    return when (item.substringBefore(':')) {
        "app" -> id.length <= 255 && packageId.matches(id)
        "steam" -> id.toIntOrNull()?.let { it > 0 && it.toString() == id } == true
        "hostapp" -> hostAppId.matches(id)
        else -> false
    }
}

internal fun validDynamic(key: String, value: String?, machine: String?): Boolean {
    if (key.startsWith(RECENT_VIDEOS)) {
        return value != null && videoSource.matches(key) && runCatching { decodeRecentVideos(value) }.isSuccess
    }
    if (key.startsWith(WATCH_LATER)) {
        if (!validWatchKey(key.removePrefix(WATCH_LATER))) return false
        if (value == null) return true
        if (value.length > 2048) return false
        return try {
            Json.encodeToString(Json.decodeFromString<SavedTitle>(value)) == value
        } catch (_: IllegalArgumentException) {
            false
        }
    }
    if (key.startsWith(LAUNCH)) return validLaunch(key, value, machine)
    if (key.startsWith(ARTWORK)) {
        val slot = ArtworkSlot.parse(key.removePrefix(ARTWORK)) ?: return false
        return validArtworkItem(slot.item) && (value == null || validArtworkUrl(value))
    }
    if (key.startsWith(APP)) {
        val pkg = key.removePrefix(APP)
        return pkg.length <= 255 && packageId.matches(pkg) && (value == null || value == PINNED || value == HIDDEN)
    }
    if (!key.startsWith(DEFAULT)) return false
    val item = key.substringAfterLast("/")
    if (item.length !in 1..512 || defaultField(item, machine) != key) return false
    return if (item.startsWith("plex:")) {
        item.removePrefix("plex:").isNotEmpty() && item.removePrefix("plex:").all(Char::isDigit) &&
            (value == null || PlayOption.entries.any { it.name == value })
    } else {
        value == null || GameOption.entries.any { it.name == value }
    }
}

private fun token(value: String?) = value != null && value.length in 1..8192 && value.all { it in '!'..'~' }

internal fun verifyField(key: String, value: String?) {
    require(value == null || value.length <= 65_536)
    when {
        key == PIN -> require(value == null || value.length <= 256 && isPinHash(value))
        key == NAME -> require(value != null && value.isNotBlank() && value.trim() == value &&
            value.length <= MAX_NAME_LENGTH && value.none(Char::isISOControl))
        key == ACCENT -> AccentColor.valueOf(requireNotNull(value))
        key == AVATAR -> AvatarArt.valueOf(requireNotNull(value))
        key == UNIT -> TemperatureUnit.valueOf(requireNotNull(value))
        key == APPS_ORDER -> AppOrder.valueOf(requireNotNull(value))
        key == SOUNDS || key == NAVIGATION || key == TOASTS || key == ALLOW_REMOTE_OVERRIDES ||
            key == BUILT_IN_PLEX_PLAYER || key == RECENT_PORTRAITS || key == CAN_CHANGE_SETTINGS || key == CAN_VIEW_CAMERAS ||
            key == CAN_WATCH_LIVE || key == LIVE_TV || key == LIVE_FREE || key == LIVE_TUNER ||
            key == LIVE_CHANGE_ON_REST || key == UPDATE_AUTO_INSTALL || key.startsWith(NOTICE) -> requireNotNull(value).toBooleanStrict()
        key == PICKER_RULE -> PickerRule.valueOf(requireNotNull(value))
        key == LOCKED_AREAS -> verifyLockedAreas(requireNotNull(value))
        key == UPDATE_INTERVAL -> require(UpdateInterval.entries.any { it.minutes.toString() == requireNotNull(value) })
        key == STATUS_BAR -> decodeStatusBar(requireNotNull(value)).let { require(it == it.normalized()) }
        key == STREAMING -> decodeStreaming(requireNotNull(value))
        key == ORDER -> require(Json.decodeFromString<List<String>>(requireNotNull(value)).all {
            it.length <= 255 && packageId.matches(it)
        })
        key == CHANNELS -> verifyChannels(Json.decodeFromString(requireNotNull(value)))
        value == null -> Unit
        key == REMOTE_BUTTONS || key == REMOTE_OVERRIDES -> {
            val bindings = Json.decodeFromString<List<Binding>>(value)
            require(bindings.isNotEmpty() && bindings.all { it.key.descriptor.isEmpty() })
            validateBindings(bindings)
        }
        key == STEAM_ID -> require(parseSteamId(value) == value)
        key == STEAM -> require(parseSteamApiKey(value) != null)
        key == GRID -> require(token(value))
        key == HOST -> require(value.isNotBlank() && value == value.trim() && gamingPcAddressError(value) == null)
        key == LOCATION -> Json.decodeFromString<GeoLocation>(value).run {
            require(latitude in -90.0..90.0 && longitude in -180.0..180.0 && name.isNotBlank() && name.length <= 256)
        }
        key == PLEX -> Json.decodeFromString<PlexGrant>(value).run { require(token(machine) && token(account)) }
        key == PLEX_USER -> Json.decodeFromString<HomeGrant>(value).run {
            require(token(machine) && token(link.uuid) && link.title.isNotBlank() && link.id > 0)
            require(if (link.admin) this.token == null else token(this.token))
        }
        key == YOUTUBE -> Json.decodeFromString<YouTubeGrant>(value).run {
            require(token(client.clientId) && token(client.clientSecret) && token(account.refreshToken))
            verifyChannels(channels)
        }
    }
}

private fun verifyChannels(ids: List<String>) = require(sanitizeChannels(ids) == ids)

private fun verifyLockedAreas(value: String) {
    if (value.isEmpty()) return
    val names = value.split(',')
    require(names.size <= 64 && names == names.sorted().distinct() && names.all(enumName::matches))
}

/** Newer builds may send values this one can't represent; those fields keep their local value. */
internal fun understood(key: String, value: String?): Boolean = when (key) {
    UNIT -> TemperatureUnit.entries.any { it.name == value }
    APPS_ORDER -> AppOrder.entries.any { it.name == value }
    PICKER_RULE -> PickerRule.entries.any { it.name == value }
    STREAMING -> value != null && runCatching { decodeStreaming(value) }.isSuccess
    else -> true
}

/** A received value as this build stores it, so dropping parts it doesn't know isn't mistaken for a local edit. */
internal fun storedForm(key: String, value: String?): String? = when {
    value == null -> null
    key == STATUS_BAR -> Json.encodeToString(StatusSettings.serializer(), decodeStatusBar(value))
    key == STREAMING -> Json.encodeToString(StreamingSettings.serializer(), decodeStreaming(value))
    key == LOCKED_AREAS -> encodeLockedAreas(decodeLockedAreas(value))
    else -> value
}

internal fun decodeStreaming(value: String): StreamingSettings = lenient.decodeFromString(StreamingSettings.serializer(), value)

internal fun decodeStatusBar(value: String): StatusSettings {
    val items = SystemItem.entries.map { it.name }.toSet()
    val choices = Visibility.entries.map { it.name }.toSet()
    val known = JsonObject(lenient.parseToJsonElement(value).jsonObject.mapValues { (name, element) ->
        when (name) {
            "systemOrder" -> JsonArray(element.jsonArray.filter { it.jsonPrimitive.content in items })
            "visibility" -> JsonObject(element.jsonObject.filter { (item, choice) ->
                item in items && choice.jsonPrimitive.content in choices
            })
            else -> element
        }
    })
    return lenient.decodeFromJsonElement(StatusSettings.serializer(), known)
}

internal fun previewProfile(id: String, fields: Map<String, Field>): Profile {
    for (key in listOf(NAME, AVATAR, ACCENT, PIN)) verifyField(key, fields.getValue(key).value)
    return Profile(
        ProfileId(id), requireNotNull(fields.getValue(NAME).value),
        AvatarArt.valueOf(requireNotNull(fields.getValue(AVATAR).value)),
        AccentColor.valueOf(requireNotNull(fields.getValue(ACCENT).value)),
        fields.getValue(PIN).value, null,
    )
}
