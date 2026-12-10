package com.garulf.overwatch.backup

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.PlayDefaultEntity
import com.garulf.overwatch.plex.play.PlayDefaultStore
import com.garulf.overwatch.plex.play.PlayDefaultEntry
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.plex.PlexServerConfig
import com.garulf.overwatch.settings.PlexSecrets
import com.garulf.overwatch.settings.SecretKeys
import com.garulf.overwatch.settings.SecretStore
import com.garulf.overwatch.settings.SettingsKeys
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.steam.SteamApiKey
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
import org.junit.Ignore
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
    ) =
        BackupService(store, secrets, prefs, playDefaults, deviceName = { "Test TV" }, clock = { Instant.parse("2026-12-08T18:05:00Z") })

    private suspend fun seedGuest(store: com.garulf.overwatch.settings.SettingsStore) {
        store.updateProfiles {
            it + Profile(ProfileId("guest"), "Guest", AvatarArt.SUN, AccentColor.GREEN, pinHash = null, plexUser = null)
        }
    }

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
    fun snapshotIncludesProfilesThatOnlyHavePlayDefaults() = runBlocking {
        val defaults = FakePlayDefaultStore(listOf(PlayDefaultEntity("guest", "plex:2", "RESUME")))
        val store = settingsStore(dataStore(folder.root, "a"))
        seedGuest(store)
        val snapshot = service(store, FakeAppPrefStore(), playDefaults = defaults).snapshot(false)
        assertEquals(listOf(PlayDefaultEntry("plex:2", "RESUME")), snapshot.profiles.single { it.id == "guest" }.playDefaults)
    }

    @Test
    fun oldBackupWithoutPlayDefaultsDecodes() {
        val json = """{"id":"owner","apps":[]}"""
        assertEquals(emptyList<PlayDefaultEntry>(), Json.decodeFromString(ProfileSection.serializer(), json).playDefaults)
    }

    private val sampleValues: Map<Preferences.Key<*>, Any> = mapOf(
        Pair(SettingsKeys.LOCATION_JSON, Json.encodeToString(GeoLocation.serializer(), chicago)),
        Pair(SettingsKeys.TEMPERATURE_UNIT, TemperatureUnit.CELSIUS.name),
        Pair(SettingsKeys.LOW_EFFECTS, true),
        Pair(SettingsKeys.APPS_ORDER, AppOrder.MOST_USED.name),
        Pair(SettingsKeys.PLEX_SERVER_JSON, Json.encodeToString(PlexServerConfig.serializer(), server)),
        Pair(SettingsKeys.STEAM_IDS_JSON, Json.encodeToString(MapSerializer(String.serializer(), String.serializer()), mapOf("owner" to steamId))),
        Pair(SettingsKeys.GAME_HOST_JSON, Json.encodeToString(GameHostConfig.serializer(), gameHost)),
        Pair(SettingsKeys.YOUTUBE_CHANNELS_JSON, Json.encodeToString(channelsSerializer, mapOf("owner" to listOf(channelOne, channelTwo)))),
    )

    private val secretSamples: Map<Preferences.Key<*>, String> = mapOf(
        Pair(SecretKeys.PLEX_ACCOUNT_TOKEN, "test-account-token"),
        Pair(SecretKeys.PLEX_SERVER_TOKEN, "test-server-token"),
        Pair(SecretKeys.STEAM_API_KEY, zeroKey),
    )

    @Test
    fun everyDeclaredSettingsKeyIsListedInAll() {
        val declared = SettingsKeys::class.java.declaredFields
            .filter { Preferences.Key::class.java.isAssignableFrom(it.type) }
            .map { field -> field.isAccessible = true; field.get(SettingsKeys) as Preferences.Key<*> }
        assertEquals(declared.toSet(), SettingsKeys.all.toSet())
    }

    @Test
    @Ignore("Task 2b")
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
    fun everyDeclaredSecretKeyIsListedInAll() {
        val declared = SecretKeys::class.java.declaredFields
            .filter { Preferences.Key::class.java.isAssignableFrom(it.type) }
            .map { field -> field.isAccessible = true; field.get(SecretKeys) as Preferences.Key<*> }
        assertEquals(declared.toSet(), SecretKeys.all.toSet())
    }

    @Test
    @Ignore("Task 2b")
    fun everySecretKeyIsCovered() = runBlocking {
        assertEquals(SecretKeys.all.toSet(), secretSamples.keys)
        val a = dataStore(folder.root, "sa")
        val b = dataStore(folder.root, "sb")
        a.edit { prefs -> secretSamples.forEach { (key, value) -> prefs[key as Preferences.Key<String>] = value } }
        val snapshot = service(settingsStore(dataStore(folder.root, "x")), FakeAppPrefStore(), secretStore(a)).snapshot(true)

        service(settingsStore(dataStore(folder.root, "y")), FakeAppPrefStore(), secretStore(b)).apply(snapshot)

        val copied = b.data.first()
        SecretKeys.all.forEach { key -> assertEquals(key.name, secretSamples[key], copied[key]) }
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
        val text = SecretsSection("test-account-token", "test-server-token").toString()
        assertFalse(text.contains("test-account-token"))
        assertFalse(text.contains("test-server-token"))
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
    fun guestOnlySteamIdIsExported() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        seedGuest(store)
        store.setSteamId(ProfileId("guest"), "76561198000000002")
        val snapshot = service(store, FakeAppPrefStore()).snapshot(false)
        assertEquals("76561198000000002", snapshot.profiles.single { it.id == "guest" }.steamId)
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
    fun channelsTravelInProfileSection() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        store.updateYouTubeChannels(ProfileId(owner)) { listOf(channelOne, channelTwo) }
        seedGuest(store)
        store.updateYouTubeChannels(ProfileId("guest")) { listOf(channelTwo) }
        val service = service(store, FakeAppPrefStore())
        val snapshot = service.snapshot(false)
        assertEquals(listOf(channelOne, channelTwo), snapshot.profiles.single { it.id == owner }.youtubeChannels)
        assertEquals(listOf(channelTwo), snapshot.profiles.single { it.id == "guest" }.youtubeChannels)

        store.updateYouTubeChannels(ProfileId(owner)) { emptyList() }
        store.updateYouTubeChannels(ProfileId("guest")) { emptyList() }
        service.apply(snapshot)
        assertEquals(
            mapOf(owner to listOf(channelOne, channelTwo), "guest" to listOf(channelTwo)),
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
        store.updateYouTubeChannels(ProfileId("guest")) { listOf(channelOne) }
        val service = service(store, FakeAppPrefStore())
        val v4 = service.snapshot(false).copy(
            profiles = listOf(ProfileSection(owner, emptyList(), youtubeChannels = listOf(channelTwo)), ProfileSection("guest", emptyList())),
        )
        service.apply(v4)
        assertEquals(mapOf(owner to listOf(channelTwo)), store.settings.first().youtubeChannels)
    }

    @Test
    fun invalidImportedChannelsDropped() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        val service = service(store, FakeAppPrefStore())
        val many = (1..205).map { "UC" + it.toString().padStart(22, '0') }
        val bad = service.snapshot(false).copy(
            profiles = listOf(
                ProfileSection(owner, emptyList(), youtubeChannels = listOf("nope", channelOne, channelOne, "@handle")),
                ProfileSection("guest", emptyList(), youtubeChannels = many),
            ),
        )
        service.apply(bad)
        val saved = store.settings.first().youtubeChannels
        assertEquals(listOf(channelOne), saved[owner])
        assertEquals(many.take(200), saved["guest"])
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

    @Test
    fun secretsOmittedByDefault() = runBlocking {
        val service = service(settingsStore(dataStore(folder.root, "a")), FakeAppPrefStore())
        assertNull(service.snapshot(false).secrets)
        assertTrue(service.snapshot(true).secrets != null)
    }
}

@Suppress("UNCHECKED_CAST")
private fun androidx.datastore.preferences.core.MutablePreferences.setAny(key: Preferences.Key<*>, value: Any) {
    when (value) {
        is String -> this[key as Preferences.Key<String>] = value
        is Boolean -> this[key as Preferences.Key<Boolean>] = value
        else -> error("add a sample type for ${key.name}")
    }
}
