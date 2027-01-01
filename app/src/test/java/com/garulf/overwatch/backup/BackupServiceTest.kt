package com.garulf.overwatch.backup

import com.garulf.overwatch.status.StatusSettings
import com.garulf.overwatch.notify.NoticeFamily
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.PlayDefaultEntity
import com.garulf.overwatch.games.NoSteamArtPins
import com.garulf.overwatch.games.SteamArtPin
import com.garulf.overwatch.games.SteamArtPinStore
import com.garulf.overwatch.plex.play.PlayDefaultStore
import com.garulf.overwatch.plex.play.PlayDefaultEntry
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.plex.PlexProfileTokens
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerRule
import com.garulf.overwatch.profile.PlexUserLink
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.StoredProfile
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.plex.PlexServerConfig
import com.garulf.overwatch.settings.PlexSecrets
import com.garulf.overwatch.settings.SecretKeys
import com.garulf.overwatch.settings.SecretStore
import com.garulf.overwatch.settings.DEFAULT_LOCKED_AREAS
import com.garulf.overwatch.settings.SettingsArea
import com.garulf.overwatch.settings.SettingsKeys
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.steam.SteamApiKey
import com.garulf.overwatch.youtube.oauth.GoogleOAuthClient
import com.garulf.overwatch.youtube.oauth.YouTubeAccount
import com.garulf.overwatch.stream.StreamClient
import com.garulf.overwatch.stream.StreamingSettings
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@Suppress("UNCHECKED_CAST")
class BackupServiceTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val chicago = GeoLocation("Chicago", "Illinois", "United States", 41.88, -87.63)
    private val owner = "owner"
    private val steamId = "76561198000000001"
    private val channelOne = "UC0000000000000000000001"
    private val channelTwo = "UC0000000000000000000002"
    private val channelsSerializer = MapSerializer(String.serializer(), ListSerializer(String.serializer()))
    private val zeroKey = "00000000000000000000000000000000"
    private val gameHost = GameHostConfig("192.168.1.20", "testhost", "11111111-2222-3333-4444-555555555555", "00:11:22:33:44:55")
    private val server = PlexServerConfig(
        "0123456789abcdef0123456789abcdef01234567", "Test Server", listOf("http://192.168.1.10:32400"), null,
    )

    private fun service(
        store: com.garulf.overwatch.settings.SettingsStore,
        prefs: AppPrefStore,
        secrets: SecretStore = secretStore(dataStore(folder.root, "unused-secrets")),
        playDefaults: PlayDefaultStore = FakePlayDefaultStore(),
        eraser: RecordingEraser = RecordingEraser(),
        artPins: SteamArtPinStore = NoSteamArtPins,
    ) =
        BackupService(store, secrets, prefs, playDefaults, eraser, deviceName = { "Test TV" }, clock = { Instant.parse("2026-12-08T18:05:00Z") }, artPins = artPins)

    private val person = "p00000001"
    private val otherPerson = "p00000002"
    private val fixtureHash = "pbkdf2-sha256\$10000\$AQIDBAUGBwgJCgsMDQ4PEA\$s+XxWKzEMmVhQgG/QA8ewfWpR5xshANaHnOTCi8IigY"
    private val kidLink = PlexUserLink(1002, "test-uuid-2", "Test Kid", false)

    private suspend fun seedPerson(
        store: com.garulf.overwatch.settings.SettingsStore,
        id: String = person,
        name: String = "Test Person",
    ) {
        store.updateProfiles {
            it + Profile(ProfileId(id), name, AvatarArt.SUN, AccentColor.ORANGE, pinHash = null, plexUser = null)
        }
    }

    private fun section(id: String, name: String? = null) = ProfileSection(id, emptyList(), name = name)

    @Test
    fun roundTripRestoresEverything() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        val prefs = FakeAppPrefStore(
            listOf(
                AppPref(owner, "plex", pinned = true, hidden = false, pinOrder = 0),
                AppPref(owner, "crossyroad", pinned = false, hidden = true, pinOrder = 0),
            ),
        )
        store.setLocation(chicago)
        store.setUnit(TemperatureUnit.CELSIUS)
        store.setLowEffects(true)
        store.setAppsOrder(AppOrder.MOST_USED)
        val originalPrefs = prefs.prefs
        val defaults = FakePlayDefaultStore(listOf(PlayDefaultEntity(owner, "plex:7", "FROM_START")))
        val originalDefaults = defaults.defaults
        val service = service(store, prefs, playDefaults = defaults)
        val snapshot = service.snapshot(includeSecrets = false)

        store.setLocation(null)
        store.setUnit(TemperatureUnit.FAHRENHEIT)
        store.setLowEffects(false)
        store.setAppsOrder(AppOrder.A_TO_Z)
        prefs.prefs = listOf(AppPref(owner, "plex", pinned = false, hidden = true, pinOrder = 5))
        defaults.defaults = listOf(PlayDefaultEntity(owner, "plex:7", "RESUME"), PlayDefaultEntity(owner, "plex:8", "PLEX_APP"))

        service.apply(snapshot)

        val restored = store.settings.first()
        assertEquals(chicago, restored.location)
        assertEquals(TemperatureUnit.CELSIUS, restored.unit)
        assertTrue(restored.lowEffects)
        assertEquals(AppOrder.MOST_USED, restored.appsOrder)
        assertEquals(originalPrefs.toSet(), prefs.prefs.toSet())
        assertEquals(originalDefaults, defaults.defaults)
    }

    private class FakeArtPins(var pins: List<SteamArtPin>) : SteamArtPinStore {
        override suspend fun pins() = pins
        override suspend fun replacePins(pins: List<SteamArtPin>) { this.pins = pins }
    }

    @Test
    fun steamArtPinsRoundTripIncludingNoArt() = runBlocking {
        val saved = listOf(SteamArtPin("doom", 2280), SteamArtPin("quake", null))
        val pins = FakeArtPins(saved)
        val service = service(settingsStore(dataStore(folder.root, "a")), FakeAppPrefStore(), artPins = pins)
        val text = BackupCodec.encode(service.snapshot(includeSecrets = false))
        val decoded = (BackupCodec.decode(text) as DecodeResult.Ok).backup
        pins.pins = emptyList()
        service.apply(decoded)
        assertEquals(saved, pins.pins)
    }

    @Test
    fun aBackupFromBeforeSteamArtPinsLeavesTheCurrentOnesAlone() = runBlocking {
        val pins = FakeArtPins(listOf(SteamArtPin("doom", 2280)))
        val service = service(settingsStore(dataStore(folder.root, "a")), FakeAppPrefStore(), artPins = pins)
        val old = service.snapshot(includeSecrets = false).copy(steamArtPins = null)
        val withoutTheKey = BackupCodec.encode(old).replace(Regex(",\\s*\"steamArtPins\": null"), "")
        service.apply((BackupCodec.decode(withoutTheKey) as DecodeResult.Ok).backup)
        assertEquals(listOf(SteamArtPin("doom", 2280)), pins.pins)
    }

    @Test
    fun absentOrUnsupportedDisplayOptionsLeaveTheTvSettingsAlone() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        val service = service(store, FakeAppPrefStore())
        store.setAutoUiScale(false)
        store.setAutoScreenSize(false)
        store.setUiScale(95)
        store.setScreenSize(92)
        val snapshot = service.snapshot(includeSecrets = false)
        val expected = store.settings.first().display
        service.apply(snapshot.copy(launcher = snapshot.launcher.copy(uiScale = null, screenSize = null, autoUiScale = null, autoScreenSize = null)))
        assertEquals(expected, store.settings.first().display)
        service.apply(snapshot.copy(launcher = snapshot.launcher.copy(uiScale = 500, screenSize = 0)))
        assertEquals(expected, store.settings.first().display)
    }

    @Test
    fun olderBackupsPreserveThePlayerChoice() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "plex"))
        val service = service(store, FakeAppPrefStore())
        val snapshot = service.snapshot(includeSecrets = false)
        store.setBuiltInPlexPlayer(true)
        service.apply(snapshot.copy(launcher = snapshot.launcher.copy(builtInPlexPlayer = null)))
        assertTrue(store.settings.first().builtInPlexPlayer)
        service.apply(snapshot)
        assertFalse(store.settings.first().builtInPlexPlayer)
    }

    @Test
    fun soundTogglesRoundTrip() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        val service = service(store, FakeAppPrefStore())
        store.setUiSounds(false)
        store.setNavigationSounds(false)
        val snapshot = service.snapshot(includeSecrets = false)
        assertEquals(false, snapshot.launcher.uiSounds)
        assertEquals(false, snapshot.launcher.navigationSounds)

        store.setUiSounds(true)
        store.setNavigationSounds(true)
        service.apply(BackupCodec.decode(BackupCodec.encode(snapshot)).let { (it as DecodeResult.Ok).backup })

        val restored = store.settings.first()
        assertFalse(restored.uiSounds)
        assertFalse(restored.navigationSounds)
    }

    @Test
    fun aBackupFromBeforeSoundsKeepsTheCurrentToggles() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        val service = service(store, FakeAppPrefStore())
        val older = service.snapshot(includeSecrets = false).let {
            it.copy(launcher = it.launcher.copy(uiSounds = null, navigationSounds = null))
        }
        store.setUiSounds(false)
        store.setNavigationSounds(false)

        service.apply(older)

        val restored = store.settings.first()
        assertFalse(restored.uiSounds)
        assertFalse(restored.navigationSounds)
    }

    @Test
    fun playDefaultsRoundTrip() = runBlocking {
        val defaults = FakePlayDefaultStore(listOf(PlayDefaultEntity(owner, "plex:7", "FROM_START")))
        val service = service(settingsStore(dataStore(folder.root, "a")), FakeAppPrefStore(), playDefaults = defaults)
        val snapshot = service.snapshot(includeSecrets = false)
        assertEquals(listOf(PlayDefaultEntry("plex:7", "FROM_START")), snapshot.profiles.single { it.id == owner }.playDefaults)
        assertTrue(BackupCodec.encode(snapshot).contains("FROM_START"))

        defaults.defaults = emptyList()
        service.apply(snapshot)
        assertEquals(listOf(PlayDefaultEntity(owner, "plex:7", "FROM_START")), defaults.defaults)
    }

    @Test
    fun playDefaultsForOtherProfileUntouched() = runBlocking {
        val guestDefault = PlayDefaultEntity("guest", "plex:2", "RESUME")
        val defaults = FakePlayDefaultStore(listOf(PlayDefaultEntity(owner, "plex:7", "FROM_START"), guestDefault))
        val service = service(settingsStore(dataStore(folder.root, "a")), FakeAppPrefStore(), playDefaults = defaults)
        val ownerOnly = service.snapshot(false).copy(
            profiles = listOf(ProfileSection(owner, emptyList(), listOf(PlayDefaultEntry("plex:9", "PLEX_APP")))),
        )
        service.apply(ownerOnly)
        assertEquals(
            setOf(guestDefault, PlayDefaultEntity(owner, "plex:9", "PLEX_APP")),
            defaults.defaults.toSet(),
        )
    }

    @Test
    fun snapshotIncludesProfilesThatOnlyHavePlayDefaultsForListedProfile() = runBlocking {
        val defaults = FakePlayDefaultStore(listOf(PlayDefaultEntity(person, "plex:2", "RESUME")))
        val store = settingsStore(dataStore(folder.root, "a"))
        seedPerson(store)
        val snapshot = service(store, FakeAppPrefStore(), playDefaults = defaults).snapshot(false)
        assertEquals(listOf(PlayDefaultEntry("plex:2", "RESUME")), snapshot.profiles.single { it.id == person }.playDefaults)
    }

    @Test
    fun oldBackupWithoutPlayDefaultsDecodes() {
        val json = """{"id":"owner","apps":[]}"""
        assertEquals(emptyList<PlayDefaultEntry>(), Json.decodeFromString(ProfileSection.serializer(), json).playDefaults)
    }

    private val youtubeClient = GoogleOAuthClient("test-client-id.apps.googleusercontent.com", "test-client-secret")
    private val youtubeAccount = YouTubeAccount("test-refresh-token", "Test Channel", 1_796_828_400_000L, 1_796_828_400_001L)

    private val sampleProfiles = listOf(
        StoredProfile("owner", "Owner", "ORBIT", "BLUE"),
        StoredProfile(person, "Test Person", "SUN", "ORANGE", fixtureHash, kidLink),
    )

    private val sampleValues: Map<Preferences.Key<*>, Any> = mapOf(
        Pair(SettingsKeys.LOCATION_JSON, Json.encodeToString(GeoLocation.serializer(), chicago)),
        Pair(SettingsKeys.TEMPERATURE_UNIT, TemperatureUnit.CELSIUS.name),
        Pair(SettingsKeys.LOW_EFFECTS, true),
        Pair(SettingsKeys.RECENT_PORTRAITS, true),
        Pair(SettingsKeys.STATUS_BAR, Json.encodeToString(StatusSettings.serializer(), StatusSettings(opacity = 60))),
        Pair(SettingsKeys.UI_SCALE, 105),
        Pair(SettingsKeys.AUTO_UI_SCALE, false),
        Pair(SettingsKeys.AUTO_SCREEN_SIZE, false),
        Pair(SettingsKeys.SCREEN_SIZE, 96),
        Pair(SettingsKeys.INTERFACE_STYLE, "NEXT"),
        Pair(SettingsKeys.COLOR_MODE, "LIGHT"),
        Pair(SettingsKeys.FEATURED_ROW, true),
        Pair(SettingsKeys.APPS_ORDER, AppOrder.MOST_USED.name),
        Pair(SettingsKeys.BUILT_IN_PLEX_PLAYER, true),
        Pair(SettingsKeys.LIVE_TV, true),
        Pair(SettingsKeys.LIVE_FREE, false),
        Pair(SettingsKeys.LIVE_TUNER, false),
        Pair(SettingsKeys.LIVE_CHANGE_ON_REST, true),
        Pair(SettingsKeys.LIVE_VIEWERS_JSON, Json.encodeToString(ListSerializer(String.serializer()), listOf(person))),
        Pair(SettingsKeys.PLEX_SERVER_JSON, Json.encodeToString(PlexServerConfig.serializer(), server)),
        Pair(SettingsKeys.STEAM_IDS_JSON, Json.encodeToString(MapSerializer(String.serializer(), String.serializer()), mapOf("owner" to steamId))),
        Pair(SettingsKeys.GAME_HOST_JSON, Json.encodeToString(GameHostConfig.serializer(), gameHost)),
        Pair(SettingsKeys.STREAMING_JSON, Json.encodeToString(StreamingSettings.serializer(), StreamingSettings(StreamClient.OVERWATCH))),
        Pair(SettingsKeys.YOUTUBE_CHANNELS_JSON, Json.encodeToString(channelsSerializer, mapOf("owner" to listOf(channelOne, channelTwo)))),
        Pair(SettingsKeys.PROFILES_JSON, Json.encodeToString(ListSerializer(StoredProfile.serializer()), sampleProfiles)),
        Pair(SettingsKeys.PICKER_RULE, PickerRule.EVERY_WAKE.name),
        Pair(SettingsKeys.UI_SOUNDS, false),
        Pair(SettingsKeys.NAVIGATION_SOUNDS, false),
        Pair(SettingsKeys.YOUTUBE_ACCOUNT_CHANNELS_JSON, Json.encodeToString(channelsSerializer, mapOf(person to listOf(channelTwo)))),
        Pair(SettingsKeys.SHOW_TOASTS, false),
        Pair(SettingsKeys.MUTED_NOTICE_FAMILIES, "BACKUP,GAME_HOST"),
        Pair(SettingsKeys.LOCKED_AREAS, "BACKUP,DISPLAY"),
        Pair(SettingsKeys.ALLOWED_PEOPLE_JSON, Json.encodeToString(ListSerializer(String.serializer()), listOf(person))),
        Pair(SettingsKeys.CAMERA_VIEWERS_JSON, Json.encodeToString(ListSerializer(String.serializer()), listOf(person))),
        Pair(SettingsKeys.TV_SYNC_ENABLED, false),
    )

    private val secretSamples: Map<Preferences.Key<*>, String> = mapOf(
        Pair(SecretKeys.PLEX_ACCOUNT_TOKEN, "test-account-token"),
        Pair(SecretKeys.PLEX_SERVER_TOKEN, "test-server-token"),
        Pair(SecretKeys.STEAM_API_KEY, zeroKey),
        Pair(SecretKeys.GRID_API_KEY, "tv-only-grid-key"),
        Pair(
            SecretKeys.PLEX_PROFILE_TOKENS_JSON,
            Json.encodeToString(
                MapSerializer(String.serializer(), PlexProfileTokens.serializer()),
                mapOf(person to PlexProfileTokens("test-uuid-2", "test-user-token", "test-server-token-2")),
            ),
        ),
        Pair(SecretKeys.YOUTUBE_OAUTH_CLIENT_JSON, Json.encodeToString(GoogleOAuthClient.serializer(), youtubeClient)),
        Pair(
            SecretKeys.YOUTUBE_PROFILE_TOKENS_JSON,
            Json.encodeToString(MapSerializer(String.serializer(), YouTubeAccount.serializer()), mapOf(person to youtubeAccount)),
        ),
    )

    @Test
    fun everyDeclaredSettingsKeyIsListedInAll() {
        val declared = SettingsKeys::class.java.declaredFields
            .filter { Preferences.Key::class.java.isAssignableFrom(it.type) }
            .map { field -> field.isAccessible = true; field.get(SettingsKeys) as Preferences.Key<*> }
        assertEquals(declared.toSet(), SettingsKeys.all.toSet())
    }

    @Test
    fun everySettingsKeyIsCovered() = runBlocking {
        assertEquals(SettingsKeys.all.toSet(), sampleValues.keys)
        val a = dataStore(folder.root, "a")
        val b = dataStore(folder.root, "b")
        a.edit { prefs ->
            sampleValues.forEach { (key, value) -> prefs.setAny(key, value) }
        }
        val snapshot = service(settingsStore(a), FakeAppPrefStore()).snapshot(includeSecrets = false)

        service(settingsStore(b), FakeAppPrefStore()).apply(snapshot)

        val copied = b.data.first()
        SettingsKeys.all.forEach { key ->
            assertEquals(key.name, sampleValues[key], copied[key])
        }
    }

    @Test
    fun aBackupFromBeforeLocksLeavesTheCurrentOnesAlone() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "locks"))
        val service = service(store, FakeAppPrefStore())
        store.setAreaLocked(SettingsArea.DISPLAY, true)
        val old = service.snapshot(includeSecrets = false).let { it.copy(launcher = it.launcher.copy(lockedAreas = null)) }
        store.setAreaLocked(SettingsArea.APPEARANCE, true)
        service.apply(old)
        assertEquals(DEFAULT_LOCKED_AREAS + SettingsArea.DISPLAY + SettingsArea.APPEARANCE, store.settings.first().locks.locked)
    }

    @Test
    fun syncSwitchRestoresAndAnOlderBackupLeavesItAlone() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "tv-sync"))
        val service = service(store, FakeAppPrefStore())
        store.setTvSyncEnabled(false)
        val backup = service.snapshot(includeSecrets = false)
        assertEquals(false, backup.launcher.tvSyncEnabled)
        store.setTvSyncEnabled(true)
        service.apply(backup)
        assertFalse(store.tvSyncEnabled.first())
        store.setTvSyncEnabled(true)
        service.apply(backup.copy(launcher = backup.launcher.copy(tvSyncEnabled = null)))
        assertTrue(store.tvSyncEnabled.first())
    }

    @Test
    fun backupRoundTripsToggles() = runBlocking {
        val source = settingsStore(dataStore(folder.root, "notices-a"))
        source.setShowToasts(false)
        source.setNoticeFamily(NoticeFamily.GAME_HOST, false)
        val text = BackupCodec.encode(service(source, FakeAppPrefStore()).snapshot(includeSecrets = false))
        val target = settingsStore(dataStore(folder.root, "notices-b"))

        service(target, FakeAppPrefStore()).apply((BackupCodec.decode(text) as DecodeResult.Ok).backup)

        val restored = target.settings.first()
        assertFalse(restored.showToasts)
        assertEquals(NoticeFamily.entries.toSet() - NoticeFamily.GAME_HOST, restored.noticeFamilies)
    }

    @Test
    fun olderBackupDefaultsAllOn() = runBlocking {
        val target = settingsStore(dataStore(folder.root, "notices-old"))
        target.setShowToasts(false)
        target.setNoticeFamily(NoticeFamily.APPS, false)
        val older = BackupCodec.decode(
            """{"schemaVersion": 4, "exportedAt": "2026-01-01T00:00:00Z", "device": "tv",
              "launcher": {"location": null, "unit": "CELSIUS", "lowEffects": false, "appsOrder": "A_TO_Z"},
              "profiles": []}""",
        ) as DecodeResult.Ok

        service(target, FakeAppPrefStore()).apply(older.backup)

        val restored = target.settings.first()
        assertTrue(restored.showToasts)
        assertEquals(NoticeFamily.entries.toSet(), restored.noticeFamilies)
    }

    @Test
    fun everyDeclaredSecretKeyIsListedInAll() {
        val declared = SecretKeys::class.java.declaredFields
            .filter { Preferences.Key::class.java.isAssignableFrom(it.type) }
            .map { field -> field.isAccessible = true; field.get(SecretKeys) as Preferences.Key<*> }
        assertEquals(declared.toSet(), SecretKeys.all.toSet())
    }

    @Test
    fun everySecretKeyIsCovered() = runBlocking {
        assertEquals(SecretKeys.all.toSet(), secretSamples.keys)
        val a = dataStore(folder.root, "sa")
        val b = dataStore(folder.root, "sb")
        a.edit { prefs -> secretSamples.forEach { (key, value) -> prefs[key as Preferences.Key<String>] = value } }
        val listed = dataStore(folder.root, "x")
        listed.edit { it[SettingsKeys.PROFILES_JSON] = sampleValues[SettingsKeys.PROFILES_JSON] as String }
        val snapshot = service(settingsStore(listed), FakeAppPrefStore(), secretStore(a)).snapshot(true)

        service(settingsStore(dataStore(folder.root, "y")), FakeAppPrefStore(), secretStore(b)).apply(snapshot)

        val copied = b.data.first()
        assertFalse(BackupCodec.encode(snapshot).contains("tv-only-grid-key"))
        assertNull(copied[SecretKeys.GRID_API_KEY])
        (SecretKeys.all - SecretKeys.GRID_API_KEY).forEach { key -> assertEquals(key.name, secretSamples[key], copied[key]) }
    }

    @Test
    fun secretsOnlyWithSwitch() = runBlocking {
        val secrets = secretStore(dataStore(folder.root, "k"))
        secrets.setPlex(PlexSecrets("test-account-token", "test-server-token"))
        val service = service(settingsStore(dataStore(folder.root, "a")), FakeAppPrefStore(), secrets)
        val without = service.snapshot(false)
        assertNull(without.secrets)
        assertFalse(BackupCodec.encode(without).contains("test-server-token"))
        assertEquals("test-server-token", service.snapshot(true).secrets?.plexServerToken)
    }

    @Test
    fun importWithoutSecretsKeepsTokens() = runBlocking {
        val secrets = secretStore(dataStore(folder.root, "k"))
        secrets.setPlex(PlexSecrets("test-account-token", "test-server-token"))
        val service = service(settingsStore(dataStore(folder.root, "a")), FakeAppPrefStore(), secrets)
        service.apply(service.snapshot(false))
        assertEquals(PlexSecrets("test-account-token", "test-server-token"), secrets.plex.first())
    }

    @Test
    fun importWithEmptySecretsClearsTokens() = runBlocking {
        val secrets = secretStore(dataStore(folder.root, "k"))
        secrets.setPlex(PlexSecrets("test-account-token", "test-server-token"))
        val service = service(settingsStore(dataStore(folder.root, "a")), FakeAppPrefStore(), secrets)
        service.apply(service.snapshot(false).copy(secrets = SecretsSection()))
        assertNull(secrets.plex.first())
    }

    @Test
    fun importWithoutPlexClearsServer() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        store.setPlexServer(server)
        val service = service(store, FakeAppPrefStore())
        service.apply(service.snapshot(false).copy(integrations = IntegrationsSection()))
        assertNull(store.settings.first().plexServer)
    }

    @Test
    fun plexServerRoundTripsThroughSnapshot() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        store.setPlexServer(server)
        val snapshot = service(store, FakeAppPrefStore()).snapshot(false)
        assertEquals(server, snapshot.integrations.plex)
    }

    @Test
    fun secretsSectionToStringRedacts() {
        val tokens = mapOf(person to PlexProfileTokens("test-uuid-2", "test-user-token", "test-server-token-2"))
        val text = SecretsSection("test-account-token", "test-server-token", plexProfileTokens = tokens).toString()
        assertFalse(text.contains("test-account-token"))
        assertFalse(text.contains("test-server-token"))
        assertFalse(text.contains("test-user-token"))
        assertTrue(text.contains("plexProfileTokens=***"))
    }

    @Test
    fun steamKeyOnlyWithSwitch() = runBlocking {
        val secrets = secretStore(dataStore(folder.root, "k"))
        secrets.setSteamApiKey(SteamApiKey(zeroKey))
        val service = service(settingsStore(dataStore(folder.root, "a")), FakeAppPrefStore(), secrets)
        assertFalse(BackupCodec.encode(service.snapshot(false)).contains(zeroKey))
        assertEquals(zeroKey, service.snapshot(true).secrets?.steamApiKey)
    }

    @Test
    fun version2ImportKeepsSteamKey() = runBlocking {
        val secrets = secretStore(dataStore(folder.root, "k"))
        secrets.setSteamApiKey(SteamApiKey(zeroKey))
        val service = service(settingsStore(dataStore(folder.root, "a")), FakeAppPrefStore(), secrets)
        service.apply(service.snapshot(true).copy(schemaVersion = 2, secrets = SecretsSection("a", "b")))
        assertEquals(SteamApiKey(zeroKey), secrets.steamApiKey.first())
    }

    @Test
    fun version2ImportKeepsSteamIdsAndGameHost() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        store.setSteamId(ProfileId(owner), steamId)
        store.updateGameHost { gameHost }
        val service = service(store, FakeAppPrefStore())
        val v2 = service.snapshot(false).copy(
            schemaVersion = 2,
            profiles = listOf(ProfileSection(owner, emptyList())),
            integrations = IntegrationsSection(),
        )
        service.apply(v2)
        assertEquals(mapOf(owner to steamId), store.settings.first().steamIds)
        assertEquals(gameHost, store.settings.first().gameHost)
    }

    @Test
    fun version3EmptySteamKeyClears() = runBlocking {
        val secrets = secretStore(dataStore(folder.root, "k"))
        secrets.setSteamApiKey(SteamApiKey(zeroKey))
        val service = service(settingsStore(dataStore(folder.root, "a")), FakeAppPrefStore(), secrets)
        service.apply(service.snapshot(false).copy(secrets = SecretsSection()))
        assertNull(secrets.steamApiKey.first())
    }

    @Test
    fun version3InvalidSteamKeyCountsAsNull() = runBlocking {
        val secrets = secretStore(dataStore(folder.root, "k"))
        secrets.setSteamApiKey(SteamApiKey(zeroKey))
        val service = service(settingsStore(dataStore(folder.root, "a")), FakeAppPrefStore(), secrets)
        service.apply(service.snapshot(false).copy(secrets = SecretsSection(steamApiKey = "not-a-hex-key")))
        assertNull(secrets.steamApiKey.first())
    }

    @Test
    fun steamIdTravelsInProfileSection() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        store.setSteamId(ProfileId(owner), steamId)
        val service = service(store, FakeAppPrefStore())
        val snapshot = service.snapshot(false)
        assertEquals(steamId, snapshot.profiles.single { it.id == owner }.steamId)

        store.setSteamId(ProfileId(owner), null)
        store.setSteamId(ProfileId("guest"), "76561198000000002")
        service.apply(snapshot)
        assertEquals(mapOf(owner to steamId), store.settings.first().steamIds)
    }

    @Test
    fun steamIdIsExportedForListedProfile() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        seedPerson(store)
        store.setSteamId(ProfileId(person), "76561198000000002")
        val snapshot = service(store, FakeAppPrefStore()).snapshot(false)
        assertEquals("76561198000000002", snapshot.profiles.single { it.id == person }.steamId)
    }

    @Test
    fun importedInvalidSteamIdIsDropped() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        val service = service(store, FakeAppPrefStore())
        val snapshot = service.snapshot(false)
        val bad = snapshot.copy(
            profiles = snapshot.profiles.map { if (it.id == owner) it.copy(steamId = "not-an-id") else it },
        )
        service.apply(bad)
        assertEquals(emptyMap<String, String>(), store.settings.first().steamIds)
    }

    @Test
    fun gameHostRoundTrip() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        store.updateGameHost { gameHost }
        val service = service(store, FakeAppPrefStore())
        val snapshot = service.snapshot(false)
        assertEquals(gameHost, snapshot.integrations.gameHost)

        store.updateGameHost { null }
        service.apply(snapshot)
        assertEquals(gameHost, store.settings.first().gameHost)
    }

    @Test
    fun version3ImportWithoutAGameHostKeepsThisTvsHost() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        store.updateGameHost { gameHost }
        val service = service(store, FakeAppPrefStore())
        service.apply(service.snapshot(false).copy(integrations = IntegrationsSection()))
        assertEquals(gameHost, store.settings.first().gameHost)
    }

    @Test
    fun channelsTravelInProfileSectionForListedProfile() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        store.updateYouTubeChannels(ProfileId(owner)) { listOf(channelOne, channelTwo) }
        seedPerson(store)
        store.updateYouTubeChannels(ProfileId(person)) { listOf(channelTwo) }
        val service = service(store, FakeAppPrefStore())
        val snapshot = service.snapshot(false)
        assertEquals(listOf(channelOne, channelTwo), snapshot.profiles.single { it.id == owner }.youtubeChannels)
        assertEquals(listOf(channelTwo), snapshot.profiles.single { it.id == person }.youtubeChannels)

        store.updateYouTubeChannels(ProfileId(owner)) { emptyList() }
        store.updateYouTubeChannels(ProfileId(person)) { emptyList() }
        service.apply(snapshot)
        assertEquals(
            mapOf(owner to listOf(channelOne, channelTwo), person to listOf(channelTwo)),
            store.settings.first().youtubeChannels,
        )
    }

    @Test
    fun version3ImportKeepsChannels() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        store.updateYouTubeChannels(ProfileId(owner)) { listOf(channelOne) }
        val service = service(store, FakeAppPrefStore())
        val v3 = service.snapshot(false).copy(
            schemaVersion = 3,
            profiles = listOf(ProfileSection(owner, emptyList())),
        )
        service.apply(v3)
        assertEquals(mapOf(owner to listOf(channelOne)), store.settings.first().youtubeChannels)
    }

    @Test
    fun version4ImportReplacesChannels() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        store.updateYouTubeChannels(ProfileId(owner)) { listOf(channelOne) }
        seedPerson(store)
        store.updateYouTubeChannels(ProfileId(person)) { listOf(channelOne) }
        val service = service(store, FakeAppPrefStore())
        val v4 = service.snapshot(false).copy(
            schemaVersion = 4,
            profiles = listOf(ProfileSection(owner, emptyList(), youtubeChannels = listOf(channelTwo)), ProfileSection(person, emptyList())),
        )
        service.apply(v4)
        assertEquals(mapOf(owner to listOf(channelTwo)), store.settings.first().youtubeChannels)
    }

    @Test
    fun invalidImportedChannelsDropped() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        seedPerson(store)
        val service = service(store, FakeAppPrefStore())
        val many = (1..205).map { "UC" + it.toString().padStart(22, '0') }
        val bad = service.snapshot(false).copy(
            schemaVersion = 4,
            profiles = listOf(
                ProfileSection(owner, emptyList(), youtubeChannels = listOf("nope", channelOne, channelOne, "@handle")),
                ProfileSection(person, emptyList(), youtubeChannels = many),
            ),
        )
        service.apply(bad)
        val saved = store.settings.first().youtubeChannels
        assertEquals(listOf(channelOne), saved[owner])
        assertEquals(many.take(200), saved[person])
    }

    @Test
    fun gameDefaultsSurvive() = runBlocking {
        val defaults = FakePlayDefaultStore(
            listOf(PlayDefaultEntity(owner, "steam:440", "MOONLIGHT"), PlayDefaultEntity(owner, "plex:7", "FROM_START")),
        )
        val service = service(settingsStore(dataStore(folder.root, "a")), FakeAppPrefStore(), playDefaults = defaults)
        val snapshot = service.snapshot(false)
        val entries = snapshot.profiles.single { it.id == owner }.playDefaults
        assertEquals(listOf(PlayDefaultEntry("plex:7", "FROM_START"), PlayDefaultEntry("steam:440", "MOONLIGHT")), entries)

        val original = defaults.defaults.toSet()
        defaults.defaults = emptyList()
        service.apply(snapshot)
        assertEquals(original, defaults.defaults.toSet())
    }

    @Test
    fun pinsForMissingAppsKept() = runBlocking {
        val prefs = FakeAppPrefStore()
        val backup = service(settingsStore(dataStore(folder.root, "a")), prefs).snapshot(false).copy(
            profiles = listOf(ProfileSection(owner, listOf(AppPrefEntry("not.installed.app", true, false, 0)))),
        )
        service(settingsStore(dataStore(folder.root, "b")), prefs).apply(backup)
        assertEquals(listOf(AppPref(owner, "not.installed.app", true, false, 0)), prefs.prefs)
    }

    private suspend fun seedTwoPeople(store: com.garulf.overwatch.settings.SettingsStore) {
        seedPerson(store)
        seedPerson(store, otherPerson, "Test Kid")
    }

    @Test
    fun profilesTravelWithNamesAvatarsAccentsAndHashes() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        store.updateProfiles { it + Profile(ProfileId(person), "Test Person", AvatarArt.SUN, AccentColor.ORANGE, fixtureHash, kidLink) }
        store.setPickerRule(PickerRule.ON_DEMAND)
        val service = service(store, FakeAppPrefStore())
        val snapshot = service.snapshot(false)
        val section = snapshot.profiles.single { it.id == person }
        assertEquals(listOf(owner, person), snapshot.profiles.map { it.id })
        assertEquals(Triple("Test Person", "SUN", "ORANGE"), Triple(section.name, section.avatar, section.accent))
        assertEquals(fixtureHash, section.pinHash)
        assertEquals(kidLink, section.plexUser)
        assertEquals("ON_DEMAND", snapshot.launcher.pickerRule)

        store.updateProfiles { listOf(OWNER_SEED) }
        store.setPickerRule(PickerRule.AFTER_30_MIN)
        service.apply(BackupCodec.decode(BackupCodec.encode(snapshot)).let { (it as DecodeResult.Ok).backup })
        val restored = store.settings.first()
        assertEquals(snapshot.profiles.map { it.id }, restored.profiles.map { it.id.value })
        assertEquals(Profile(ProfileId(person), "Test Person", AvatarArt.SUN, AccentColor.ORANGE, fixtureHash, kidLink), restored.profiles[1])
        assertEquals(PickerRule.ON_DEMAND, restored.pickerRule)
    }

    @Test
    fun version5ImportRemovesMissingProfiles() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        seedTwoPeople(store)
        val eraser = RecordingEraser()
        val service = service(store, FakeAppPrefStore(), eraser = eraser)
        val file = service.snapshot(false).let { it.copy(profiles = it.profiles.filter { s -> s.id != otherPerson }) }
        service.apply(file)
        assertEquals(listOf(otherPerson), eraser.erased)
        assertEquals(listOf(owner, person), store.settings.first().profiles.map { it.id.value })
    }

    @Test
    fun version5ImportWithoutOwnerSeedsOwner() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        store.setSteamId(ProfileId(owner), steamId)
        val prefs = FakeAppPrefStore(listOf(AppPref(owner, "old", pinned = true, hidden = false, pinOrder = 0)))
        val defaults = FakePlayDefaultStore(listOf(PlayDefaultEntity(owner, "plex:1", "RESUME")))
        val service = service(store, prefs, playDefaults = defaults)
        service.apply(service.snapshot(false).copy(profiles = listOf(section(person, "Test Person"))))
        val after = store.settings.first()
        val profiles = after.profiles
        assertEquals(OWNER_SEED, profiles[0])
        assertEquals(listOf(owner, person), profiles.map { it.id.value })
        assertEquals(emptyMap<String, String>(), after.steamIds)
        assertEquals(emptyList<AppPref>(), prefs.prefs)
        assertEquals(emptyList<PlayDefaultEntity>(), defaults.defaults)
    }

    @Test
    fun version5CapsAndDedups() = runBlocking {
        val ids = (1..8).map { "p0000000$it" }
        val sections = ids.map { section(it, "Name $it") } + section(ids.first(), "Duplicate")
        assertEquals(9, sections.size)
        val store = settingsStore(dataStore(folder.root, "a"))
        val service = service(store, FakeAppPrefStore())
        service.apply(service.snapshot(false).copy(profiles = sections))
        val profiles = store.settings.first().profiles
        assertEquals(6, profiles.size)
        assertEquals(listOf(owner) + ids.take(5), profiles.map { it.id.value })
        assertEquals("Name p00000001", profiles[1].name)
    }

    @Test
    fun badProfileIdsDropped() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        val service = service(store, FakeAppPrefStore())
        val sections = listOf(
            section("guest", "Guest"),
            section("P00000001", "Upper"),
            section("p0000001", "Short"),
            section(otherPerson, "   "),
            section("p00000003", "A name that is far too long to keep"),
        )
        service.apply(service.snapshot(false).copy(profiles = sections))
        val profiles = store.settings.first().profiles
        assertEquals(listOf(owner, otherPerson, "p00000003"), profiles.map { it.id.value })
        assertEquals(otherPerson, profiles[1].name)
        assertEquals("A name that is far t", profiles[2].name)
    }

    @Test
    fun version4ImportKeepsOtherProfiles() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        seedPerson(store)
        store.setSteamId(ProfileId(person), "76561198000000002")
        store.updateYouTubeChannels(ProfileId(person)) { listOf(channelTwo) }
        store.setSteamId(ProfileId(owner), "76561198000000003")
        val personPref = AppPref(person, "plex", pinned = true, hidden = false, pinOrder = 1)
        val personDefault = PlayDefaultEntity(person, "plex:2", "RESUME")
        val prefs = FakeAppPrefStore(listOf(personPref, AppPref(owner, "old", pinned = true, hidden = false, pinOrder = 0)))
        val defaults = FakePlayDefaultStore(listOf(personDefault))
        val eraser = RecordingEraser()
        val service = service(store, prefs, playDefaults = defaults, eraser = eraser)
        val v4 = service.snapshot(false).copy(
            schemaVersion = 4,
            profiles = listOf(
                ProfileSection(
                    owner,
                    listOf(AppPrefEntry("new", true, false, 0)),
                    steamId = steamId,
                    youtubeChannels = listOf(channelOne),
                ),
            ),
        )
        service.apply(v4)
        val after = store.settings.first()
        assertEquals(listOf(owner, person), after.profiles.map { it.id.value })
        assertEquals(mapOf(owner to steamId, person to "76561198000000002"), after.steamIds)
        assertEquals(mapOf(owner to listOf(channelOne), person to listOf(channelTwo)), after.youtubeChannels)
        assertEquals(setOf(AppPref(owner, "new", true, false, 0), personPref), prefs.prefs.toSet())
        assertEquals(listOf(personDefault), defaults.defaults)
        assertEquals(emptyList<String>(), eraser.erased)
    }

    @Test
    fun version4IgnoresUnknownProfileIds() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        val prefs = FakeAppPrefStore()
        val service = service(store, prefs)
        val v4 = service.snapshot(false).copy(
            schemaVersion = 4,
            profiles = listOf(
                ProfileSection(owner, emptyList()),
                ProfileSection(otherPerson, listOf(AppPrefEntry("x", true, false, 0)), steamId = steamId, youtubeChannels = listOf(channelOne)),
            ),
        )
        service.apply(v4)
        val after = store.settings.first()
        assertEquals(listOf(owner), after.profiles.map { it.id.value })
        assertEquals(emptyMap<String, String>(), after.steamIds)
        assertEquals(emptyMap<String, List<String>>(), after.youtubeChannels)
        assertEquals(emptyList<AppPref>(), prefs.prefs)
    }

    @Test
    fun orphanRowsNotExported() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        store.setSteamId(ProfileId("ghost"), steamId)
        store.updateYouTubeChannels(ProfileId("ghost")) { listOf(channelOne) }
        val prefs = FakeAppPrefStore(listOf(AppPref("ghost", "plex", true, false, 0)))
        val defaults = FakePlayDefaultStore(listOf(PlayDefaultEntity("ghost", "plex:7", "RESUME")))
        val snapshot = service(store, prefs, playDefaults = defaults).snapshot(false)
        assertEquals(listOf(owner), snapshot.profiles.map { it.id })
        assertEquals(emptyList<AppPrefEntry>(), snapshot.profiles.single().apps)
        assertFalse(BackupCodec.encode(snapshot).contains("ghost"))
    }

    @Test
    fun profileTokensOnlyWithSwitch() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        seedPerson(store)
        val secrets = secretStore(dataStore(folder.root, "k"))
        val tokens = PlexProfileTokens("test-uuid-2", "test-user-token", "test-server-token-2")
        secrets.updatePlexProfileTokens { mapOf(person to tokens, "ghost" to tokens) }
        val service = service(store, FakeAppPrefStore(), secrets)
        val without = service.snapshot(false)
        assertNull(without.secrets)
        assertFalse(BackupCodec.encode(without).contains("test-user-token"))
        assertEquals(mapOf(person to tokens), service.snapshot(true).secrets?.plexProfileTokens)
    }

    @Test
    fun importWithoutSecretsKeepsProfileTokens() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        seedPerson(store)
        val secrets = secretStore(dataStore(folder.root, "k"))
        val tokens = PlexProfileTokens("test-uuid-2", "test-user-token", "test-server-token-2")
        secrets.updatePlexProfileTokens { mapOf(person to tokens) }
        val service = service(store, FakeAppPrefStore(), secrets)
        service.apply(service.snapshot(false))
        assertEquals(mapOf(person to tokens), secrets.plexProfileTokens.first())
    }

    @Test
    fun version4SecretsKeepProfileTokens() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        seedPerson(store)
        val secrets = secretStore(dataStore(folder.root, "k"))
        val tokens = PlexProfileTokens("test-uuid-2", "test-user-token", "test-server-token-2")
        secrets.updatePlexProfileTokens { mapOf(person to tokens) }
        val service = service(store, FakeAppPrefStore(), secrets)
        service.apply(service.snapshot(true).copy(schemaVersion = 4, secrets = SecretsSection("a", "b")))
        assertEquals(mapOf(person to tokens), secrets.plexProfileTokens.first())
    }

    @Test
    fun importedProfilesNameFallbackIsOwnerSeedNameOrIdCutToTwenty() {
        assertEquals("p00000001", importedProfiles(listOf(section(person)))[1].name)
        assertEquals("Owner", importedProfiles(listOf(section(owner)))[0].name)
        assertEquals("Owner", importedProfiles(listOf(section(owner, "  ")))[0].name)
        assertEquals(listOf(OWNER_SEED), importedProfiles(listOf(section("nope"))))
        assertEquals("X", importedProfiles(listOf(section(person, " X ")))[1].name)
    }

    @Test
    fun secretsOmittedByDefault() = runBlocking {
        val service = service(settingsStore(dataStore(folder.root, "a")), FakeAppPrefStore())
        assertNull(service.snapshot(false).secrets)
        assertTrue(service.snapshot(true).secrets != null)
    }

    private suspend fun seedYouTube(secrets: SecretStore) {
        secrets.setYouTubeClient(youtubeClient)
        secrets.updateYouTubeAccounts { mapOf(person to youtubeAccount, "ghost" to youtubeAccount) }
    }

    @Test
    fun youtubeSecretsOnlyWithSwitch() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        seedPerson(store)
        val secrets = secretStore(dataStore(folder.root, "k"))
        seedYouTube(secrets)
        val service = service(store, FakeAppPrefStore(), secrets)
        val without = BackupCodec.encode(service.snapshot(false))
        assertFalse(without.contains("test-client-id"))
        assertFalse(without.contains("test-client-secret"))
        assertFalse(without.contains("test-refresh-token"))
        val with = service.snapshot(true).secrets!!
        assertEquals(youtubeClient, with.youtubeOAuthClient)
        assertEquals(mapOf(person to youtubeAccount), with.youtubeAccounts)
    }

    @Test
    fun youtubeSecretsRestoreOnAnotherTv() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        seedPerson(store)
        val source = secretStore(dataStore(folder.root, "k"))
        seedYouTube(source)
        val snapshot = service(store, FakeAppPrefStore(), source).snapshot(true)
        val target = secretStore(dataStore(folder.root, "t"))
        service(settingsStore(dataStore(folder.root, "b")), FakeAppPrefStore(), target).apply(snapshot)
        assertEquals(youtubeClient, target.youtubeClient.first())
        assertEquals(mapOf(person to youtubeAccount), target.youtubeAccounts.first())
    }

    @Test
    fun importWithoutSecretsKeepsYouTubeSecrets() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        seedPerson(store)
        val secrets = secretStore(dataStore(folder.root, "k"))
        seedYouTube(secrets)
        val service = service(store, FakeAppPrefStore(), secrets)
        service.apply(service.snapshot(false))
        assertEquals(youtubeClient, secrets.youtubeClient.first())
        assertEquals(setOf(person, "ghost"), secrets.youtubeAccounts.first().keys)
    }

    @Test
    fun version5SecretsKeepYouTubeSecrets() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        seedPerson(store)
        val secrets = secretStore(dataStore(folder.root, "k"))
        seedYouTube(secrets)
        val service = service(store, FakeAppPrefStore(), secrets)
        service.apply(service.snapshot(true).copy(schemaVersion = 5, secrets = SecretsSection("a", "b")))
        assertEquals(youtubeClient, secrets.youtubeClient.first())
        assertEquals(setOf(person, "ghost"), secrets.youtubeAccounts.first().keys)
    }

    @Test
    fun version6SecretsWithoutYouTubeClearThem() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        seedPerson(store)
        val secrets = secretStore(dataStore(folder.root, "k"))
        seedYouTube(secrets)
        val service = service(store, FakeAppPrefStore(), secrets)
        service.apply(service.snapshot(true).copy(secrets = SecretsSection("a", "b")))
        assertNull(secrets.youtubeClient.first())
        assertEquals(emptyMap<String, YouTubeAccount>(), secrets.youtubeAccounts.first())
    }

    @Test
    fun accountChannelsTravelInProfileSection() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        seedPerson(store)
        store.setYouTubeAccountChannels(ProfileId(person), listOf(channelOne, channelTwo))
        val snapshot = service(store, FakeAppPrefStore()).snapshot(false)
        assertEquals(listOf(channelOne, channelTwo), snapshot.profiles.single { it.id == person }.youtubeAccountChannels)
        val target = settingsStore(dataStore(folder.root, "b"))
        service(target, FakeAppPrefStore()).apply(snapshot)
        assertEquals(mapOf(person to listOf(channelOne, channelTwo)), target.settings.first().youtubeAccountChannels)
    }

    @Test
    fun version5ImportKeepsAccountChannels() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        seedPerson(store)
        store.setYouTubeAccountChannels(ProfileId(person), listOf(channelOne))
        val service = service(store, FakeAppPrefStore())
        service.apply(service.snapshot(false).copy(schemaVersion = 5, profiles = listOf(section(owner), section(person))))
        assertEquals(mapOf(person to listOf(channelOne)), store.settings.first().youtubeAccountChannels)
    }

    @Test
    fun youtubeSecretsSectionToStringRedacts() {
        val text = SecretsSection(youtubeOAuthClient = youtubeClient, youtubeAccounts = mapOf(person to youtubeAccount)).toString()
        assertFalse(text.contains("test-client"))
        assertFalse(text.contains("test-refresh-token"))
    }
}

@Suppress("UNCHECKED_CAST")
private fun androidx.datastore.preferences.core.MutablePreferences.setAny(key: Preferences.Key<*>, value: Any) {
    when (value) {
        is String -> this[key as Preferences.Key<String>] = value
        is Boolean -> this[key as Preferences.Key<Boolean>] = value
        is Int -> this[key as Preferences.Key<Int>] = value
        else -> error("add a sample type for ${key.name}")
    }
}
