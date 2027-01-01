package com.garulf.overwatch.settings

import com.garulf.overwatch.status.StatusSettings
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.garulf.overwatch.backup.RestoreCategory
import com.garulf.overwatch.backup.RestoreSelection
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.plex.PlexServerConfig
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerRule
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.StoredProfile
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.profile.isPinHash
import com.garulf.overwatch.profile.normalizeProfiles
import com.garulf.overwatch.profile.toProfile
import com.garulf.overwatch.profile.toStored
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.stream.StreamingSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

object SettingsKeys {
    val LOCATION_JSON = stringPreferencesKey("location_json")
    val TEMPERATURE_UNIT = stringPreferencesKey("temperature_unit")
    val LOW_EFFECTS = booleanPreferencesKey("low_effects")
    val RECENT_PORTRAITS = booleanPreferencesKey("recent_portraits")
    val AUTO_UI_SCALE = booleanPreferencesKey("auto_ui_scale")
    val AUTO_SCREEN_SIZE = booleanPreferencesKey("auto_screen_size")
    val STATUS_BAR = stringPreferencesKey("status_bar")
    val UI_SCALE = intPreferencesKey("ui_scale")
    val SCREEN_SIZE = intPreferencesKey("screen_size")
    val INTERFACE_STYLE = stringPreferencesKey("interface_style")
    val COLOR_MODE = stringPreferencesKey("color_mode")
    val FEATURED_ROW = booleanPreferencesKey("featured_row")

    val APPS_ORDER = stringPreferencesKey("apps_order")

    val PLEX_SERVER_JSON = stringPreferencesKey("plex_server_json")
    val BUILT_IN_PLEX_PLAYER = booleanPreferencesKey("built_in_plex_player")
    val LIVE_TV = booleanPreferencesKey("live_tv")
    val LIVE_FREE = booleanPreferencesKey("live_free")
    val LIVE_TUNER = booleanPreferencesKey("live_tuner")
    val LIVE_CHANGE_ON_REST = booleanPreferencesKey("live_change_on_rest")

    val STEAM_IDS_JSON = stringPreferencesKey("steam_ids_json")
    val GAME_HOST_JSON = stringPreferencesKey("game_host_json")
    val STREAMING_JSON = stringPreferencesKey("streaming_json")

    val YOUTUBE_CHANNELS_JSON = stringPreferencesKey("youtube_channels_json")
    val YOUTUBE_ACCOUNT_CHANNELS_JSON = stringPreferencesKey("youtube_account_channels_json")

    val PROFILES_JSON = stringPreferencesKey("profiles_json")
    val PICKER_RULE = stringPreferencesKey("picker_rule")

    val UI_SOUNDS = booleanPreferencesKey("ui_sounds")
    val NAVIGATION_SOUNDS = booleanPreferencesKey("navigation_sounds")
    val SHOW_TOASTS = booleanPreferencesKey("show_toasts")
    val MUTED_NOTICE_FAMILIES = stringPreferencesKey("muted_notice_families")

    val LOCKED_AREAS = stringPreferencesKey("locked_areas")
    val ALLOWED_PEOPLE_JSON = stringPreferencesKey("allowed_people_json")
    val CAMERA_VIEWERS_JSON = stringPreferencesKey("camera_viewers_json")
    val LIVE_VIEWERS_JSON = stringPreferencesKey("live_viewers_json")

    val TV_SYNC_ENABLED = booleanPreferencesKey("tv_sync_enabled")

    val all: List<Preferences.Key<*>> = listOf(
        LOCATION_JSON, TEMPERATURE_UNIT, LOW_EFFECTS, APPS_ORDER, PLEX_SERVER_JSON, BUILT_IN_PLEX_PLAYER, STEAM_IDS_JSON, GAME_HOST_JSON,
        YOUTUBE_CHANNELS_JSON, PROFILES_JSON, PICKER_RULE, UI_SOUNDS, NAVIGATION_SOUNDS, YOUTUBE_ACCOUNT_CHANNELS_JSON,
        SHOW_TOASTS, MUTED_NOTICE_FAMILIES, STATUS_BAR, UI_SCALE, SCREEN_SIZE, AUTO_UI_SCALE, AUTO_SCREEN_SIZE, INTERFACE_STYLE,
        COLOR_MODE, FEATURED_ROW, RECENT_PORTRAITS, LOCKED_AREAS, ALLOWED_PEOPLE_JSON, CAMERA_VIEWERS_JSON, STREAMING_JSON, TV_SYNC_ENABLED,
        LIVE_TV, LIVE_FREE, LIVE_TUNER, LIVE_CHANGE_ON_REST, LIVE_VIEWERS_JSON,
    )
}

private val lenientJson = Json { ignoreUnknownKeys = true }

private val steamIdsSerializer = MapSerializer(String.serializer(), String.serializer())
private val profilesSerializer = ListSerializer(StoredProfile.serializer())
private val peopleSerializer = ListSerializer(String.serializer())
private val youtubeChannelsSerializer = MapSerializer(String.serializer(), ListSerializer(String.serializer()))

internal fun decodeInterfaceStyle(name: String): InterfaceStyle? = InterfaceStyle.entries.firstOrNull { it.name == name }

internal fun decodeColorMode(name: String): ColorMode? = ColorMode.entries.firstOrNull { it.name == name }

fun resetOnCorruption() = ReplaceFileCorruptionHandler<Preferences> { emptyPreferences() }

class SettingsStore(
    private val dataStore: DataStore<Preferences>,
    private val defaultUnit: TemperatureUnit,
    private val readRetryDelayMs: Long = 1_000,
) {
    private fun readablePreferences(fallback: Boolean) = dataStore.data.retryWhen { cause, _ ->
        if (cause !is IOException) throw cause
        if (fallback) emit(emptyPreferences())
        delay(readRetryDelayMs)
        true
    }

    private val readable = readablePreferences(fallback = true)
    val settings: Flow<LauncherSettings> = readable.map(::readSettings)
    internal val settingsForUsers = readablePreferences(fallback = false).map { prefs ->
        MainSettings(readSettings(prefs), prefs[SettingsKeys.TV_SYNC_ENABLED] ?: true)
    }

    val tvSyncEnabled: Flow<Boolean> = readable.map { it[SettingsKeys.TV_SYNC_ENABLED] ?: true }.distinctUntilChanged()

    suspend fun setTvSyncEnabled(on: Boolean) {
        dataStore.edit { it[SettingsKeys.TV_SYNC_ENABLED] = on }
    }

    // Never infer an unlocked owner from the UI's recovery value.
    internal suspend fun settingsForRestore(): LauncherSettings? {
        val prefs = try {
            dataStore.data.first()
        } catch (_: IOException) {
            return null
        }
        val current = readSettings(prefs)
        prefs[SettingsKeys.PROFILES_JSON]?.let { raw ->
            if (decodeProfiles(raw) != current.profiles.map { it.toStored() }) return null
        }
        return current
    }

    // A recovery value shown by the UI must never become an outbound edit.
    internal suspend fun settingsForSync(): LauncherSettings {
        val prefs = dataStore.data.first()
        prefs[SettingsKeys.PROFILES_JSON]?.let { raw ->
            val stored = requireNotNull(decodeProfiles(raw))
            require(stored == readProfiles(prefs).map { it.toStored() })
            require(stored.all { it.pinHash == null || isPinHash(it.pinHash) })
        }
        prefs[SettingsKeys.APPS_ORDER]?.let { requireNotNull(decodeAppOrder(it)) }
        prefs[SettingsKeys.TEMPERATURE_UNIT]?.let { requireNotNull(decodeUnit(it)) }
        prefs[SettingsKeys.STEAM_IDS_JSON]?.let { requireNotNull(decodeSteamIds(it)) }
        prefs[SettingsKeys.YOUTUBE_CHANNELS_JSON]?.let { requireNotNull(decodeYouTubeChannels(it)) }
        prefs[SettingsKeys.YOUTUBE_ACCOUNT_CHANNELS_JSON]?.let { requireNotNull(decodeYouTubeChannels(it)) }
        prefs[SettingsKeys.PLEX_SERVER_JSON]?.let { requireNotNull(decodePlexServer(it)) }
        prefs[SettingsKeys.GAME_HOST_JSON]?.let { requireNotNull(decodeGameHost(it)) }
        prefs[SettingsKeys.LOCATION_JSON]?.let { requireNotNull(decodeLocation(it)) }
        prefs[SettingsKeys.STATUS_BAR]?.let { Json.decodeFromString(StatusSettings.serializer(), it) }
        prefs[SettingsKeys.PICKER_RULE]?.let { requireNotNull(decodePickerRule(it)) }
        prefs[SettingsKeys.STREAMING_JSON]?.let { requireNotNull(decodeStreaming(it)) }
        return readSettings(prefs)
    }

    private fun readSettings(prefs: Preferences): LauncherSettings =
        LauncherSettings(
            location = prefs[SettingsKeys.LOCATION_JSON]?.let(::decodeLocation),
            unit = prefs[SettingsKeys.TEMPERATURE_UNIT]?.let(::decodeUnit) ?: defaultUnit,
            lowEffects = prefs[SettingsKeys.LOW_EFFECTS] ?: false,
            recentPortraits = prefs[SettingsKeys.RECENT_PORTRAITS] ?: false,
            statusBar = prefs.readStatusBar(),
            display = DisplaySettings(
                autoUiScale = prefs[SettingsKeys.AUTO_UI_SCALE] ?: true,
                autoScreenSize = prefs[SettingsKeys.AUTO_SCREEN_SIZE] ?: true,
                uiScale = prefs[SettingsKeys.UI_SCALE]?.takeIf { it in DisplaySettings.uiScales } ?: 100,
                screenSize = prefs[SettingsKeys.SCREEN_SIZE]?.takeIf { it in DisplaySettings.screenSizes } ?: 100,
                interfaceStyle = prefs[SettingsKeys.INTERFACE_STYLE]?.let(::decodeInterfaceStyle) ?: InterfaceStyle.BIG_PICTURE,
                colorMode = prefs[SettingsKeys.COLOR_MODE]?.let(::decodeColorMode) ?: ColorMode.DARK,
                featuredRow = prefs[SettingsKeys.FEATURED_ROW] ?: false,
            ),
            appsOrder = prefs[SettingsKeys.APPS_ORDER]?.let(::decodeAppOrder) ?: AppOrder.A_TO_Z,
            plexServer = prefs[SettingsKeys.PLEX_SERVER_JSON]?.let(::decodePlexServer),
            builtInPlexPlayer = prefs[SettingsKeys.BUILT_IN_PLEX_PLAYER] ?: false,
            liveTv = prefs[SettingsKeys.LIVE_TV] ?: false,
            liveFree = prefs[SettingsKeys.LIVE_FREE] ?: true,
            liveTuner = prefs[SettingsKeys.LIVE_TUNER] ?: true,
            liveChangeOnRest = prefs[SettingsKeys.LIVE_CHANGE_ON_REST] ?: false,
            steamIds = prefs[SettingsKeys.STEAM_IDS_JSON]?.let(::decodeSteamIds).orEmpty(),
            gameHost = prefs[SettingsKeys.GAME_HOST_JSON]?.let(::decodeGameHost),
            streaming = prefs[SettingsKeys.STREAMING_JSON]?.let(::decodeStreaming) ?: StreamingSettings(),
            youtubeChannels = prefs[SettingsKeys.YOUTUBE_CHANNELS_JSON]?.let(::decodeYouTubeChannels).orEmpty(),
            youtubeAccountChannels = prefs[SettingsKeys.YOUTUBE_ACCOUNT_CHANNELS_JSON]?.let(::decodeYouTubeChannels).orEmpty(),
            profiles = readProfiles(prefs),
            pickerRule = prefs[SettingsKeys.PICKER_RULE]?.let(::decodePickerRule) ?: PickerRule.AFTER_30_MIN,
            uiSounds = prefs[SettingsKeys.UI_SOUNDS] ?: true,
            navigationSounds = prefs[SettingsKeys.NAVIGATION_SOUNDS] ?: true,
            showToasts = prefs[SettingsKeys.SHOW_TOASTS] ?: true,
            noticeFamilies = NoticeFamily.entries.toSet() - decodeMutedFamilies(prefs[SettingsKeys.MUTED_NOTICE_FAMILIES]),
            locks = prefs.readLocks(),
        )

    private fun Preferences.readLocks() = SettingsLocks(
        locked = decodeLockedAreas(this[SettingsKeys.LOCKED_AREAS]),
        allowed = readPeople(SettingsKeys.ALLOWED_PEOPLE_JSON),
        cameraViewers = readPeople(SettingsKeys.CAMERA_VIEWERS_JSON),
        liveViewers = readPeople(SettingsKeys.LIVE_VIEWERS_JSON),
    )

    private fun Preferences.readPeople(key: Preferences.Key<String>): Set<ProfileId> =
        this[key]
            ?.let { runCatching { Json.decodeFromString(peopleSerializer, it) }.getOrNull() }
            .orEmpty()
            .mapTo(mutableSetOf(), ::ProfileId)

    private fun MutablePreferences.writePeople(key: Preferences.Key<String>, people: Set<ProfileId>) {
        val ids = people.filterNot { it.isOwner }.map { it.value }.sorted()
        if (ids.isEmpty()) remove(key) else this[key] = Json.encodeToString(peopleSerializer, ids)
    }

    private fun MutablePreferences.writeLocks(locks: SettingsLocks) {
        this[SettingsKeys.LOCKED_AREAS] = encodeLockedAreas(locks.locked)
        writePeople(SettingsKeys.ALLOWED_PEOPLE_JSON, locks.allowed)
        writePeople(SettingsKeys.CAMERA_VIEWERS_JSON, locks.cameraViewers)
        writePeople(SettingsKeys.LIVE_VIEWERS_JSON, locks.liveViewers)
    }

    suspend fun setAreaLocked(area: SettingsArea, locked: Boolean) {
        dataStore.edit { prefs ->
            val current = decodeLockedAreas(prefs[SettingsKeys.LOCKED_AREAS])
            prefs[SettingsKeys.LOCKED_AREAS] = encodeLockedAreas(if (locked) current + area else current - area)
        }
    }

    suspend fun setCanChangeSettings(person: ProfileId, allowed: Boolean) =
        setPermission(SettingsKeys.ALLOWED_PEOPLE_JSON, person, allowed)

    suspend fun setCanViewCameras(person: ProfileId, allowed: Boolean) =
        setPermission(SettingsKeys.CAMERA_VIEWERS_JSON, person, allowed)

    suspend fun setCanWatchLive(person: ProfileId, allowed: Boolean) =
        setPermission(SettingsKeys.LIVE_VIEWERS_JSON, person, allowed)

    private suspend fun setPermission(key: Preferences.Key<String>, person: ProfileId, allowed: Boolean) {
        dataStore.edit { prefs ->
            val current = prefs.readPeople(key)
            prefs.writePeople(key, if (allowed) current + person else current - person)
        }
    }

    suspend fun replaceLocks(locks: SettingsLocks) {
        dataStore.edit { it.writeLocks(locks) }
    }

    val profiles: Flow<List<Profile>> = settings.map { it.profiles }.distinctUntilChanged()

    val locks: Flow<SettingsLocks> = settings.map { it.locks }.distinctUntilChanged()

    suspend fun updateProfiles(transform: (List<Profile>) -> List<Profile>) {
        dataStore.edit { prefs ->
            val current = readProfiles(prefs)
            val updated = normalizeProfiles(transform(current))
            if (updated == current) return@edit
            prefs[SettingsKeys.PROFILES_JSON] = Json.encodeToString(profilesSerializer, updated.map { it.toStored() })
        }
    }

    suspend fun setPickerRule(rule: PickerRule) {
        dataStore.edit { it[SettingsKeys.PICKER_RULE] = rule.name }
    }

    suspend fun forgetProfile(id: ProfileId) {
        dataStore.edit { prefs ->
            prefs.writeSteamIds(prefs[SettingsKeys.STEAM_IDS_JSON]?.let(::decodeSteamIds).orEmpty() - id.value)
            prefs.writeYouTubeChannels(prefs[SettingsKeys.YOUTUBE_CHANNELS_JSON]?.let(::decodeYouTubeChannels).orEmpty() - id.value)
            prefs.writeChannelLists(
                SettingsKeys.YOUTUBE_ACCOUNT_CHANNELS_JSON,
                prefs[SettingsKeys.YOUTUBE_ACCOUNT_CHANNELS_JSON]?.let(::decodeYouTubeChannels).orEmpty() - id.value,
            )
            for (key in listOf(SettingsKeys.ALLOWED_PEOPLE_JSON, SettingsKeys.CAMERA_VIEWERS_JSON, SettingsKeys.LIVE_VIEWERS_JSON)) {
                prefs.writePeople(key, prefs.readPeople(key) - id)
            }
        }
    }

    private fun readProfiles(prefs: Preferences): List<Profile> {
        val stored = prefs[SettingsKeys.PROFILES_JSON]?.let(::decodeProfiles) ?: return listOf(OWNER_SEED)
        return normalizeProfiles(stored.mapNotNull { it.toProfile() })
    }

    private fun decodeProfiles(json: String): List<StoredProfile>? =
        runCatching { Json.decodeFromString(profilesSerializer, json) }.getOrNull()

    private fun decodePickerRule(name: String): PickerRule? = PickerRule.entries.firstOrNull { it.name == name }

    suspend fun setLocation(location: GeoLocation?) {
        dataStore.edit { prefs ->
            if (location == null) {
                prefs.remove(SettingsKeys.LOCATION_JSON)
            } else {
                prefs[SettingsKeys.LOCATION_JSON] = Json.encodeToString(GeoLocation.serializer(), location)
            }
        }
    }

    suspend fun setUnit(unit: TemperatureUnit) {
        dataStore.edit { it[SettingsKeys.TEMPERATURE_UNIT] = unit.name }
    }

    suspend fun setShowToasts(enabled: Boolean) {
        dataStore.edit { it[SettingsKeys.SHOW_TOASTS] = enabled }
    }

    suspend fun setNoticeFamily(family: NoticeFamily, enabled: Boolean) {
        dataStore.edit { prefs ->
            val muted = decodeMutedFamilies(prefs[SettingsKeys.MUTED_NOTICE_FAMILIES])
            prefs.writeMutedFamilies(if (enabled) muted - family else muted + family)
        }
    }

    private fun Preferences.readStatusBar(): StatusSettings {
        val text = this[SettingsKeys.STATUS_BAR] ?: return StatusSettings()
        return try {
            Json.decodeFromString(StatusSettings.serializer(), text).normalized()
        } catch (_: IllegalArgumentException) {
            StatusSettings()
        }
    }

    suspend fun updateStatusBar(transform: (StatusSettings) -> StatusSettings) {
        dataStore.edit { prefs ->
            prefs[SettingsKeys.STATUS_BAR] = Json.encodeToString(StatusSettings.serializer(), transform(prefs.readStatusBar()).normalized())
        }
    }

    suspend fun setAutoUiScale(enabled: Boolean) {
        dataStore.edit { it[SettingsKeys.AUTO_UI_SCALE] = enabled }
    }

    suspend fun setAutoScreenSize(enabled: Boolean) {
        dataStore.edit { it[SettingsKeys.AUTO_SCREEN_SIZE] = enabled }
    }

    suspend fun setUiScale(percent: Int) {
        dataStore.edit { it.writeDisplay(uiScale = percent) }
    }

    suspend fun setScreenSize(percent: Int) {
        dataStore.edit { it.writeDisplay(screenSize = percent) }
    }

    private fun MutablePreferences.writeDisplay(uiScale: Int? = null, screenSize: Int? = null) {
        if (uiScale != null && uiScale in DisplaySettings.uiScales) this[SettingsKeys.UI_SCALE] = uiScale
        if (screenSize != null && screenSize in DisplaySettings.screenSizes) this[SettingsKeys.SCREEN_SIZE] = screenSize
    }

    suspend fun setInterfaceStyle(style: InterfaceStyle) {
        dataStore.edit { it[SettingsKeys.INTERFACE_STYLE] = style.name }
    }

    suspend fun setColorMode(mode: ColorMode) {
        dataStore.edit { it[SettingsKeys.COLOR_MODE] = mode.name }
    }

    suspend fun setFeaturedRow(enabled: Boolean) {
        dataStore.edit { it[SettingsKeys.FEATURED_ROW] = enabled }
    }

    suspend fun setLowEffects(enabled: Boolean) {
        dataStore.edit { it[SettingsKeys.LOW_EFFECTS] = enabled }
    }

    suspend fun setRecentPortraits(enabled: Boolean) {
        dataStore.edit { it[SettingsKeys.RECENT_PORTRAITS] = enabled }
    }

    suspend fun setUiSounds(enabled: Boolean) {
        dataStore.edit { it[SettingsKeys.UI_SOUNDS] = enabled }
    }

    suspend fun setNavigationSounds(enabled: Boolean) {
        dataStore.edit { it[SettingsKeys.NAVIGATION_SOUNDS] = enabled }
    }

    suspend fun setAppsOrder(order: AppOrder) {
        dataStore.edit { it[SettingsKeys.APPS_ORDER] = order.name }
    }

    suspend fun setBuiltInPlexPlayer(enabled: Boolean) {
        dataStore.edit { it[SettingsKeys.BUILT_IN_PLEX_PLAYER] = enabled }
    }

    suspend fun setLiveTv(enabled: Boolean) {
        dataStore.edit { it[SettingsKeys.LIVE_TV] = enabled }
    }

    suspend fun setLiveFree(enabled: Boolean) {
        dataStore.edit { it[SettingsKeys.LIVE_FREE] = enabled }
    }

    suspend fun setLiveTuner(enabled: Boolean) {
        dataStore.edit { it[SettingsKeys.LIVE_TUNER] = enabled }
    }

    suspend fun setLiveChangeOnRest(enabled: Boolean) {
        dataStore.edit { it[SettingsKeys.LIVE_CHANGE_ON_REST] = enabled }
    }

    suspend fun updateStreaming(transform: (StreamingSettings) -> StreamingSettings) {
        dataStore.edit { prefs ->
            val current = prefs[SettingsKeys.STREAMING_JSON]?.let(::decodeStreaming) ?: StreamingSettings()
            prefs[SettingsKeys.STREAMING_JSON] = Json.encodeToString(StreamingSettings.serializer(), transform(current))
        }
    }

    suspend fun setPlexServer(config: PlexServerConfig?) {
        dataStore.edit { it.writePlexServer(config) }
    }

    suspend fun setSteamId(profile: ProfileId, steamId: String?) {
        dataStore.edit { prefs ->
            val ids = prefs[SettingsKeys.STEAM_IDS_JSON]?.let(::decodeSteamIds).orEmpty()
            prefs.writeSteamIds(if (steamId == null) ids - profile.value else ids + (profile.value to steamId))
        }
    }

    suspend fun updateGameHost(transform: (GameHostConfig?) -> GameHostConfig?) {
        dataStore.edit { prefs ->
            prefs.writeGameHost(transform(prefs[SettingsKeys.GAME_HOST_JSON]?.let(::decodeGameHost)))
        }
    }

    suspend fun updateYouTubeChannels(profile: ProfileId, transform: (List<String>) -> List<String>) {
        dataStore.edit { prefs ->
            val lists = prefs[SettingsKeys.YOUTUBE_CHANNELS_JSON]?.let(::decodeYouTubeChannels).orEmpty()
            val updated = transform(lists[profile.value].orEmpty())
            prefs.writeYouTubeChannels(if (updated.isEmpty()) lists - profile.value else lists + (profile.value to updated))
        }
    }

    suspend fun setYouTubeAccountChannels(profile: ProfileId, ids: List<String>) {
        dataStore.edit { prefs ->
            if (readProfiles(prefs).none { it.id == profile }) return@edit
            val lists = prefs[SettingsKeys.YOUTUBE_ACCOUNT_CHANNELS_JSON]?.let(::decodeYouTubeChannels).orEmpty()
            prefs.writeChannelLists(
                SettingsKeys.YOUTUBE_ACCOUNT_CHANNELS_JSON,
                if (ids.isEmpty()) lists - profile.value else lists + (profile.value to ids),
            )
        }
    }

    private fun MutablePreferences.writeHouse(updated: HouseSettings) {
        if (updated.location == null) remove(SettingsKeys.LOCATION_JSON)
        else this[SettingsKeys.LOCATION_JSON] = Json.encodeToString(GeoLocation.serializer(), updated.location)
        this[SettingsKeys.TEMPERATURE_UNIT] = updated.unit.name
        this[SettingsKeys.APPS_ORDER] = updated.appsOrder.name
        this[SettingsKeys.UI_SOUNDS] = updated.uiSounds
        this[SettingsKeys.NAVIGATION_SOUNDS] = updated.navigationSounds
        this[SettingsKeys.SHOW_TOASTS] = updated.showToasts
        writeMutedFamilies(NoticeFamily.entries.toSet() - updated.noticeFamilies)
        this[SettingsKeys.STATUS_BAR] = Json.encodeToString(StatusSettings.serializer(), updated.statusBar)
        this[SettingsKeys.PICKER_RULE] = updated.pickerRule.name
        this[SettingsKeys.RECENT_PORTRAITS] = updated.recentPortraits
        this[SettingsKeys.STREAMING_JSON] = Json.encodeToString(StreamingSettings.serializer(), updated.streaming)
    }

    internal suspend fun followMainUser(main: MainSettings) {
        dataStore.edit { prefs ->
            val current = readSettings(prefs)
            val display = main.display
            val house = main.house
            if ((prefs[SettingsKeys.TV_SYNC_ENABLED] ?: true) != main.tvSyncEnabled) {
                prefs[SettingsKeys.TV_SYNC_ENABLED] = main.tvSyncEnabled
            }
            if (display != current.display) {
                prefs.writeDisplay(display.uiScale, display.screenSize)
                prefs[SettingsKeys.AUTO_UI_SCALE] = display.autoUiScale
                prefs[SettingsKeys.AUTO_SCREEN_SIZE] = display.autoScreenSize
                prefs[SettingsKeys.INTERFACE_STYLE] = display.interfaceStyle.name
                prefs[SettingsKeys.COLOR_MODE] = display.colorMode.name
                prefs[SettingsKeys.FEATURED_ROW] = display.featuredRow
            }
            if (main.lowEffects != current.lowEffects) prefs[SettingsKeys.LOW_EFFECTS] = main.lowEffects
            if (main.plexPlayer != current.builtInPlexPlayer) prefs[SettingsKeys.BUILT_IN_PLEX_PLAYER] = main.plexPlayer
            if (main.liveFree != current.liveFree) prefs[SettingsKeys.LIVE_FREE] = main.liveFree
            if (main.liveTuner != current.liveTuner) prefs[SettingsKeys.LIVE_TUNER] = main.liveTuner
            if (main.liveChangeOnRest != current.liveChangeOnRest) prefs[SettingsKeys.LIVE_CHANGE_ON_REST] = main.liveChangeOnRest
            if (house != null && house != current.houseSettings()) {
                prefs.writeHouse(house)
                prefs[SettingsKeys.LOCKED_AREAS] = encodeLockedAreas(house.lockedAreas)
                if (house.gameHostAddress != current.gameHost?.address) {
                    prefs.writeGameHost(house.gameHostAddress?.let { GameHostConfig(it) })
                }
            }
        }
    }

    internal suspend fun applySync(expected: LauncherSettings, updated: LauncherSettings, beforeWrite: () -> Unit = {}) {
        if (expected == updated) return
        dataStore.edit { prefs ->
            check(readSettings(prefs) == expected)
            beforeWrite()
            prefs.writeHouse(updated.houseSettings())
            prefs.writeGameHost(updated.gameHost)
            prefs.writePlexServer(updated.plexServer)
            prefs.writeSteamIds(updated.steamIds)
            prefs.writeYouTubeChannels(updated.youtubeChannels)
            prefs.writeChannelLists(SettingsKeys.YOUTUBE_ACCOUNT_CHANNELS_JSON, updated.youtubeAccountChannels)
            prefs[SettingsKeys.PROFILES_JSON] = Json.encodeToString(profilesSerializer, updated.profiles.map { it.toStored() })
            prefs[SettingsKeys.BUILT_IN_PLEX_PLAYER] = updated.builtInPlexPlayer
            prefs[SettingsKeys.LIVE_TV] = updated.liveTv
            prefs[SettingsKeys.LIVE_FREE] = updated.liveFree
            prefs[SettingsKeys.LIVE_TUNER] = updated.liveTuner
            prefs[SettingsKeys.LIVE_CHANGE_ON_REST] = updated.liveChangeOnRest
            prefs.writeLocks(updated.locks)
        }
    }

    suspend fun replaceAll(
        location: GeoLocation?,
        unit: TemperatureUnit,
        lowEffects: Boolean,
        appsOrder: AppOrder,
        plexServer: PlexServerConfig?,
        steamIds: Map<String, String>?,
        gameHost: GameHostConfig?,
        youtubeChannels: Map<String, List<String>>?,
        profiles: List<Profile>?,
        pickerRule: PickerRule?,
        uiSounds: Boolean? = null,
        navigationSounds: Boolean? = null,
        youtubeAccountChannels: Map<String, List<String>>? = null,
        showToasts: Boolean = true,
        noticeFamilies: Set<NoticeFamily> = NoticeFamily.entries.toSet(),
        uiScale: Int? = null,
        screenSize: Int? = null,
        autoUiScale: Boolean? = null,
        autoScreenSize: Boolean? = null,
        interfaceStyle: InterfaceStyle? = null,
        colorMode: ColorMode? = null,
        featuredRow: Boolean? = null,
        statusBar: StatusSettings? = null,
        builtInPlexPlayer: Boolean? = null,
        liveTv: Boolean? = null,
        liveFree: Boolean? = null,
        liveTuner: Boolean? = null,
        liveChangeOnRest: Boolean? = null,
        recentPortraits: Boolean? = null,
        streaming: StreamingSettings? = null,
        tvSyncEnabled: Boolean? = null,
        selection: RestoreSelection = RestoreSelection.Full,
    ) {
        dataStore.edit { prefs ->
            if (RestoreCategory.INTEGRATIONS in selection) {
                if (location == null) {
                    prefs.remove(SettingsKeys.LOCATION_JSON)
                } else {
                    prefs[SettingsKeys.LOCATION_JSON] = Json.encodeToString(GeoLocation.serializer(), location)
                }
                prefs[SettingsKeys.TEMPERATURE_UNIT] = unit.name
                if (builtInPlexPlayer != null) prefs[SettingsKeys.BUILT_IN_PLEX_PLAYER] = builtInPlexPlayer
                if (liveTv != null) prefs[SettingsKeys.LIVE_TV] = liveTv
                if (liveFree != null) prefs[SettingsKeys.LIVE_FREE] = liveFree
                if (liveTuner != null) prefs[SettingsKeys.LIVE_TUNER] = liveTuner
                if (liveChangeOnRest != null) prefs[SettingsKeys.LIVE_CHANGE_ON_REST] = liveChangeOnRest
                if (streaming != null) prefs[SettingsKeys.STREAMING_JSON] = Json.encodeToString(StreamingSettings.serializer(), streaming)
                if (steamIds != null) prefs.writeSteamIds(steamIds)
                if (youtubeChannels != null) prefs.writeYouTubeChannels(youtubeChannels)
                prefs.writeGameHost(gameHost)
            }
            if (RestoreCategory.APPEARANCE in selection) {
                prefs[SettingsKeys.LOW_EFFECTS] = lowEffects
                prefs.writeDisplay(uiScale, screenSize)
                if (statusBar != null) {
                    prefs[SettingsKeys.STATUS_BAR] = Json.encodeToString(StatusSettings.serializer(), statusBar.normalized())
                }
                if (autoUiScale != null) prefs[SettingsKeys.AUTO_UI_SCALE] = autoUiScale
                if (autoScreenSize != null) prefs[SettingsKeys.AUTO_SCREEN_SIZE] = autoScreenSize
                if (interfaceStyle != null) prefs[SettingsKeys.INTERFACE_STYLE] = interfaceStyle.name
                if (colorMode != null) prefs[SettingsKeys.COLOR_MODE] = colorMode.name
                if (featuredRow != null) prefs[SettingsKeys.FEATURED_ROW] = featuredRow
                if (recentPortraits != null) prefs[SettingsKeys.RECENT_PORTRAITS] = recentPortraits
                if (uiSounds != null) prefs[SettingsKeys.UI_SOUNDS] = uiSounds
                if (navigationSounds != null) prefs[SettingsKeys.NAVIGATION_SOUNDS] = navigationSounds
            }
            if (RestoreCategory.HOME in selection) prefs[SettingsKeys.APPS_ORDER] = appsOrder.name
            if (RestoreCategory.PROFILES in selection) {
                if (profiles != null) {
                    prefs[SettingsKeys.PROFILES_JSON] = Json.encodeToString(profilesSerializer, normalizeProfiles(profiles).map { it.toStored() })
                }
                if (pickerRule != null) prefs[SettingsKeys.PICKER_RULE] = pickerRule.name
            }
            if (RestoreCategory.NOTIFICATIONS in selection) {
                prefs[SettingsKeys.SHOW_TOASTS] = showToasts
                prefs.writeMutedFamilies(NoticeFamily.entries.toSet() - noticeFamilies)
            }
            if (selection == RestoreSelection.Full) {
                prefs.writePlexServer(plexServer)
                if (tvSyncEnabled != null) prefs[SettingsKeys.TV_SYNC_ENABLED] = tvSyncEnabled
                if (youtubeAccountChannels != null) prefs.writeChannelLists(SettingsKeys.YOUTUBE_ACCOUNT_CHANNELS_JSON, youtubeAccountChannels)
            }
        }
    }

    private fun MutablePreferences.writeMutedFamilies(muted: Set<NoticeFamily>) {
        if (muted.isEmpty()) {
            remove(SettingsKeys.MUTED_NOTICE_FAMILIES)
        } else {
            this[SettingsKeys.MUTED_NOTICE_FAMILIES] = encodeMutedFamilies(muted)
        }
    }

    private fun MutablePreferences.writeSteamIds(ids: Map<String, String>) {
        if (ids.isEmpty()) {
            remove(SettingsKeys.STEAM_IDS_JSON)
        } else {
            this[SettingsKeys.STEAM_IDS_JSON] = Json.encodeToString(steamIdsSerializer, ids)
        }
    }

    private fun MutablePreferences.writeYouTubeChannels(lists: Map<String, List<String>>) =
        writeChannelLists(SettingsKeys.YOUTUBE_CHANNELS_JSON, lists)

    private fun MutablePreferences.writeChannelLists(key: Preferences.Key<String>, lists: Map<String, List<String>>) {
        if (lists.isEmpty()) {
            remove(key)
        } else {
            this[key] = Json.encodeToString(youtubeChannelsSerializer, lists)
        }
    }

    private fun decodeYouTubeChannels(json: String): Map<String, List<String>>? =
        runCatching { Json.decodeFromString(youtubeChannelsSerializer, json) }.getOrNull()

    private fun MutablePreferences.writeGameHost(config: GameHostConfig?) {
        if (config == null) {
            remove(SettingsKeys.GAME_HOST_JSON)
        } else {
            this[SettingsKeys.GAME_HOST_JSON] = Json.encodeToString(GameHostConfig.serializer(), config)
        }
    }

    private fun decodeSteamIds(json: String): Map<String, String>? =
        runCatching { Json.decodeFromString(steamIdsSerializer, json) }.getOrNull()

    private fun decodeStreaming(json: String): StreamingSettings? =
        runCatching { lenientJson.decodeFromString(StreamingSettings.serializer(), json) }.getOrNull()

    private fun decodeGameHost(json: String): GameHostConfig? =
        runCatching { Json.decodeFromString(GameHostConfig.serializer(), json) }.getOrNull()

    private fun MutablePreferences.writePlexServer(config: PlexServerConfig?) {
        if (config == null) {
            remove(SettingsKeys.PLEX_SERVER_JSON)
        } else {
            this[SettingsKeys.PLEX_SERVER_JSON] = Json.encodeToString(PlexServerConfig.serializer(), config)
        }
    }

    private fun decodePlexServer(json: String): PlexServerConfig? =
        runCatching { Json.decodeFromString(PlexServerConfig.serializer(), json) }.getOrNull()

    private fun decodeAppOrder(name: String): AppOrder? =
        AppOrder.entries.firstOrNull { it.name == name }

    private fun decodeLocation(json: String): GeoLocation? =
        runCatching { Json.decodeFromString(GeoLocation.serializer(), json) }.getOrNull()

    private fun decodeUnit(name: String): TemperatureUnit? =
        TemperatureUnit.entries.firstOrNull { it.name == name }
}

fun encodeMutedFamilies(muted: Set<NoticeFamily>): String = muted.map { it.name }.sorted().joinToString(",")

fun decodeMutedFamilies(text: String?): Set<NoticeFamily> =
    text.orEmpty().split(",").mapNotNull { name -> NoticeFamily.entries.firstOrNull { it.name == name } }.toSet()
