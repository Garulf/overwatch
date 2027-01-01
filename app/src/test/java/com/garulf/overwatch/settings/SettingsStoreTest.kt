package com.garulf.overwatch.settings

import com.garulf.overwatch.status.StatusSettings
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.garulf.overwatch.shelf.AppOrder
import androidx.datastore.preferences.core.emptyPreferences
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.plex.PlexServerConfig
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerRule
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import java.io.IOException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SettingsStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val profilesDataStore by lazy {
        PreferenceDataStoreFactory.create(produceFile = { File(folder.root, "s.preferences_pb") })
    }

    private fun store() = SettingsStore(profilesDataStore, TemperatureUnit.FAHRENHEIT)

    @Test
    fun statusBarSurvivesReloadAndInvalidPreferences() = runBlocking {
        store().updateStatusBar { it.copy(opacity = 0, seconds = 10, excluded = setOf("player")) }
        store().updateStatusBar { it.copy(enabled = true) }
        assertEquals(StatusSettings(enabled = true, opacity = 0, seconds = 10, excluded = setOf("player")), store().settings.first().statusBar)
        profilesDataStore.edit { it[SettingsKeys.STATUS_BAR] = "broken" }
        assertEquals(StatusSettings(), store().settings.first().statusBar)
    }

    @Test
    fun defaultsApplyWhenEmpty() = runBlocking {
        val settings = store().settings.first()
        assertNull(settings.location)
        assertEquals(TemperatureUnit.FAHRENHEIT, settings.unit)
        assertEquals(false, settings.lowEffects)
        assertEquals(DisplaySettings(100, 100), settings.display)
        assertEquals(AppOrder.A_TO_Z, settings.appsOrder)
    }

    @Test
    fun plexUsesExternalAppUntilEnabledAndRemembersBothChoices() = runBlocking {
        assertEquals(false, store().settings.first().builtInPlexPlayer)
        store().setBuiltInPlexPlayer(true)
        assertEquals(true, store().settings.first().builtInPlexPlayer)
        store().setBuiltInPlexPlayer(false)
        assertEquals(false, store().settings.first().builtInPlexPlayer)
    }

    @Test
    fun recentShelfUsesWideArtUntilPortraitsAreTurnedOn() = runBlocking {
        assertEquals(false, store().settings.first().recentPortraits)
        store().setRecentPortraits(true)
        assertEquals(true, store().settings.first().recentPortraits)
        store().setRecentPortraits(false)
        assertEquals(false, store().settings.first().recentPortraits)
    }

    @Test
    fun displaySettingsPersistIndependentlyAndIgnoreUnsupportedValues() = runBlocking {
        store().setUiScale(110)
        store().setScreenSize(94)
        assertEquals(DisplaySettings(110, 94), store().settings.first().display)
        profilesDataStore.edit {
            it[SettingsKeys.UI_SCALE] = 0
            it[SettingsKeys.SCREEN_SIZE] = 101
        }
        assertEquals(DisplaySettings(), store().settings.first().display)
    }

    @Test
    fun interfaceStyleStartsAsBigPictureAndIgnoresUnknownNames() = runBlocking {
        assertEquals(InterfaceStyle.BIG_PICTURE, store().settings.first().display.interfaceStyle)
        store().setInterfaceStyle(InterfaceStyle.NEXT)
        assertEquals(InterfaceStyle.NEXT, store().settings.first().display.interfaceStyle)
        profilesDataStore.edit { it[SettingsKeys.INTERFACE_STYLE] = "LCARS" }
        assertEquals(InterfaceStyle.BIG_PICTURE, store().settings.first().display.interfaceStyle)
    }

    @Test
    fun featuredRowIsOptInAndSurvivesReload() = runBlocking {
        assertEquals(false, store().settings.first().display.featuredRow)
        store().setFeaturedRow(true)
        assertTrue(store().settings.first().display.featuredRow)
    }

    @Test
    fun colorModeStartsDarkAndIgnoresUnknownNames() = runBlocking {
        assertEquals(ColorMode.DARK, store().settings.first().display.colorMode)
        store().setColorMode(ColorMode.SUN)
        assertEquals(ColorMode.SUN, store().settings.first().display.colorMode)
        profilesDataStore.edit { it[SettingsKeys.COLOR_MODE] = "SEPIA" }
        assertEquals(ColorMode.DARK, store().settings.first().display.colorMode)
    }

    @Test
    fun automaticScalingUsesAndroidDefaultsAndRemembersManualValues() = runBlocking {
        store().setUiScale(105)
        store().setScreenSize(94)
        assertEquals(1f, store().settings.first().display.uiFactor)
        assertEquals(1f, store().settings.first().display.screenFraction)
        store().setAutoUiScale(false)
        store().setAutoScreenSize(false)
        assertEquals(1.05f, store().settings.first().display.uiFactor)
        assertEquals(0.94f, store().settings.first().display.screenFraction)
    }

    private val kid = Profile(ProfileId("p00000001"), "Test Kid", AvatarArt.SUN, AccentColor.GREEN, pinHash = null, plexUser = null)

    private suspend fun rawProfilesJson() = profilesDataStore.data.first()[SettingsKeys.PROFILES_JSON]

    @Test
    fun profilesSeedOwnerWhenAbsent() = runBlocking {
        val store = store()
        assertEquals(listOf(OWNER_SEED), store.profiles.first())
        assertEquals(listOf(OWNER_SEED), store.settings.first().profiles)
        assertNull(rawProfilesJson())
    }

    @Test
    fun updateProfilesRoundTrips() = runBlocking {
        val store = store()
        store.updateProfiles { it + kid }
        assertEquals(listOf(OWNER_SEED, kid), store.profiles.first())
        store.updateProfiles { listOf(kid) }
        assertEquals(listOf(OWNER_SEED, kid), store.profiles.first())
    }

    @Test
    fun updateProfilesThatChangeNothingWriteNothing() = runBlocking {
        val store = store()
        store.updateProfiles { it }
        store.updateProfiles { it.filter { profile -> profile.id == kid.id } }
        assertNull(rawProfilesJson())
        store.updateProfiles { it + kid }
        val written = rawProfilesJson()
        store.updateProfiles { it }
        assertEquals(written, rawProfilesJson())
    }

    @Test
    fun replaceAllWithoutProfilesOrRuleLeavesThemUnwritten() = runBlocking {
        val store = store()
        store.replaceAll(null, TemperatureUnit.CELSIUS, false, AppOrder.A_TO_Z, null, emptyMap(), null, emptyMap(), null, null)
        assertNull(rawProfilesJson())
        assertNull(profilesDataStore.data.first()[SettingsKeys.PICKER_RULE])
        store.replaceAll(null, TemperatureUnit.CELSIUS, false, AppOrder.A_TO_Z, null, emptyMap(), null, emptyMap(), listOf(OWNER_SEED, kid), PickerRule.ON_DEMAND)
        assertEquals(listOf(OWNER_SEED, kid), store.profiles.first())
        assertEquals(PickerRule.ON_DEMAND, store.settings.first().pickerRule)
    }

    @Test
    fun undecodableProfilesFallBackToOwner() = runBlocking {
        val store = store()
        store.updateProfiles { it + kid }
        profilesDataStore.edit { it[SettingsKeys.PROFILES_JSON] = "not json" }
        assertEquals(listOf(OWNER_SEED), store.profiles.first())
        assertNull(store.settingsForRestore())
    }

    @Test
    fun pickerRuleDefaultAndSet() = runBlocking {
        val store = store()
        assertEquals(PickerRule.AFTER_30_MIN, store.settings.first().pickerRule)
        store.setPickerRule(PickerRule.ON_DEMAND)
        assertEquals(PickerRule.ON_DEMAND, store.settings.first().pickerRule)
    }

    @Test
    fun forgetProfileDropsItsMaps() = runBlocking {
        val store = store()
        store.setSteamId(ProfileId("owner"), "76561198000000001")
        store.setSteamId(kid.id, "76561198000000002")
        store.updateYouTubeChannels(ProfileId("owner")) { listOf("UC0000000000000000000001") }
        store.updateYouTubeChannels(kid.id) { listOf("UC0000000000000000000002") }
        store.forgetProfile(kid.id)
        val settings = store.settings.first()
        assertEquals(mapOf("owner" to "76561198000000001"), settings.steamIds)
        assertEquals(mapOf("owner" to listOf("UC0000000000000000000001")), settings.youtubeChannels)
    }

    @Test
    fun steamIdPerProfile() = runBlocking {
        val store = store()
        store.setSteamId(ProfileId("owner"), "76561198000000001")
        store.setSteamId(ProfileId("guest"), "76561198000000002")
        assertEquals(
            mapOf("owner" to "76561198000000001", "guest" to "76561198000000002"),
            store.settings.first().steamIds,
        )
        store.setSteamId(ProfileId("guest"), null)
        assertEquals(mapOf("owner" to "76561198000000001"), store.settings.first().steamIds)
    }

    @Test
    fun youtubeChannelsPerProfile() = runBlocking {
        val store = store()
        store.updateYouTubeChannels(ProfileId("owner")) { it + "UC0000000000000000000001" }
        store.updateYouTubeChannels(ProfileId("guest")) { it + "UC0000000000000000000002" }
        assertEquals(
            mapOf("owner" to listOf("UC0000000000000000000001"), "guest" to listOf("UC0000000000000000000002")),
            store.settings.first().youtubeChannels,
        )
    }

    @Test
    fun updateYouTubeChannelsSeesCurrentList() = runBlocking {
        val store = store()
        store.updateYouTubeChannels(ProfileId("owner")) { it + "UC0000000000000000000001" }
        store.updateYouTubeChannels(ProfileId("owner")) { it + "UC0000000000000000000002" }
        assertEquals(
            listOf("UC0000000000000000000001", "UC0000000000000000000002"),
            store.settings.first().youtubeChannels["owner"],
        )
    }

    @Test
    fun emptyListRemovesProfile() = runBlocking {
        val store = store()
        store.updateYouTubeChannels(ProfileId("owner")) { it + "UC0000000000000000000001" }
        store.updateYouTubeChannels(ProfileId("guest")) { it + "UC0000000000000000000002" }
        store.updateYouTubeChannels(ProfileId("owner")) { emptyList() }
        assertEquals(mapOf("guest" to listOf("UC0000000000000000000002")), store.settings.first().youtubeChannels)
        store.updateYouTubeChannels(ProfileId("guest")) { emptyList() }
        assertEquals(emptyMap<String, List<String>>(), store.settings.first().youtubeChannels)
    }

    @Test
    fun gameHostRoundTrip() = runBlocking {
        val store = store()
        val host = GameHostConfig("192.168.1.20", "testhost", "11111111-2222-3333-4444-555555555555", "00:11:22:33:44:55")
        store.updateGameHost { host }
        assertEquals(host, store.settings.first().gameHost)
        store.updateGameHost { null }
        assertNull(store.settings.first().gameHost)
    }

    @Test
    fun updateGameHostAppliesTransformOnCurrentValue() = runBlocking {
        val store = store()
        store.updateGameHost { GameHostConfig("192.168.1.20") }
        store.updateGameHost { GameHostConfig("192.168.1.21") }
        store.updateGameHost { it?.copy(name = "testhost") }
        assertEquals(GameHostConfig("192.168.1.21", "testhost"), store.settings.first().gameHost)
        store.updateGameHost { null }
        store.updateGameHost { it?.copy(name = "late") }
        assertNull(store.settings.first().gameHost)
    }

    @Test
    fun soundTogglesDefaultOnAndRoundTrip() = runBlocking {
        val store = store()
        assertEquals(true to true, store.settings.first().let { it.uiSounds to it.navigationSounds })
        store.setUiSounds(false)
        store.setNavigationSounds(false)
        assertEquals(false to false, store.settings.first().let { it.uiSounds to it.navigationSounds })
        store.setUiSounds(true)
        assertEquals(true to false, store.settings.first().let { it.uiSounds to it.navigationSounds })
    }

    @Test
    fun valuesRoundTrip() = runBlocking {
        val store = store()
        val place = GeoLocation("Chicago", "Illinois", "United States", 41.88, -87.63)
        store.setLocation(place)
        store.setUnit(TemperatureUnit.CELSIUS)
        store.setLowEffects(true)
        store.setAppsOrder(AppOrder.MOST_USED)
        assertEquals(
            LauncherSettings(place, TemperatureUnit.CELSIUS, true, AppOrder.MOST_USED),
            store.settings.first(),
        )
        store.setLocation(null)
        assertNull(store.settings.first().location)
    }

    @Test
    fun plexServerRoundTrip() = runBlocking {
        val store = store()
        val server = PlexServerConfig("0123456789abcdef0123456789abcdef01234567", "Test Server", listOf("http://192.168.1.10:32400"), "http://192.168.1.10:32400")
        store.setPlexServer(server)
        assertEquals(server, store.settings.first().plexServer)
        store.setPlexServer(null)
        assertNull(store.settings.first().plexServer)
    }

    @Test
    fun settingsFlowSurvivesReadError() = runBlocking {
        val backing = MutableStateFlow<Preferences>(emptyPreferences())
        var reads = 0
        val flaky = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow {
                if (reads++ == 0) throw IOException("disk")
                emitAll(backing)
            }
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                backing.value = transform(backing.value)
                return backing.value
            }
        }
        val store = SettingsStore(flaky, TemperatureUnit.CELSIUS, readRetryDelayMs = 1)
        val emitted = async { store.settings.transformWhile { emit(it); !it.lowEffects }.toList() }
        store.setLowEffects(true)
        val settings = withTimeout(5_000) { emitted.await() }
        assertEquals(LauncherSettings(null, TemperatureUnit.CELSIUS, false, AppOrder.A_TO_Z), settings.first())
        assertTrue(settings.last().lowEffects)

        reads = 0
        val shared = withTimeout(5_000) { store.settingsForUsers.first() }
        assertTrue(shared.lowEffects)
    }

    @Test
    fun everyKeyIsListed() {
        assertEquals(
            setOf("location_json", "temperature_unit", "low_effects", "apps_order", "plex_server_json", "built_in_plex_player",
                "steam_ids_json", "game_host_json", "youtube_channels_json", "profiles_json", "picker_rule",
                "ui_sounds", "navigation_sounds",
                "youtube_account_channels_json",
                "status_bar", "show_toasts", "muted_notice_families", "ui_scale", "screen_size", "auto_ui_scale", "auto_screen_size", "interface_style", "color_mode", "featured_row",
                "recent_portraits", "locked_areas", "allowed_people_json", "camera_viewers_json", "streaming_json", "tv_sync_enabled",
                "live_tv", "live_free", "live_tuner", "live_change_on_rest", "live_viewers_json",
            ),
            SettingsKeys.all.map { it.name }.toSet(),
        )
        assertEquals(35, SettingsKeys.all.size)
    }

    @Test
    fun tvSyncSwitchDefaultsOnAndSurvivesReload() = runBlocking {
        assertTrue(store().tvSyncEnabled.first())
        store().setTvSyncEnabled(false)
        assertEquals(false, store().tvSyncEnabled.first())
    }

    @Test
    fun locksStartAtTheDefaultsAndSurviveReload() = runBlocking {
        assertEquals(SettingsLocks(), store().settings.first().locks)
        store().setAreaLocked(SettingsArea.DISPLAY, true)
        store().setAreaLocked(SettingsArea.BACKUP, false)
        store().setCanChangeSettings(kid.id, true)
        store().setCanChangeSettings(ProfileId("owner"), true)
        assertEquals(
            SettingsLocks(DEFAULT_LOCKED_AREAS + SettingsArea.DISPLAY - SettingsArea.BACKUP, setOf(kid.id)),
            store().settings.first().locks,
        )
    }

    @Test
    fun unlockingEveryAreaIsKept() = runBlocking {
        val store = store()
        DEFAULT_LOCKED_AREAS.forEach { store.setAreaLocked(it, false) }
        assertEquals(emptySet<SettingsArea>(), store.settings.first().locks.locked)
    }

    @Test
    fun forgetProfileDropsTheirPermission() = runBlocking {
        val store = store()
        store.setCanChangeSettings(kid.id, true)
        store.forgetProfile(kid.id)
        assertEquals(emptySet<ProfileId>(), store.settings.first().locks.allowed)
    }

    @Test
    fun liveTvIsOffAndItsViewersLeaveWithThePerson() = runBlocking {
        assertFalse(store().settings.first().liveTv)
        store().setLiveTv(true)
        store().setCanWatchLive(kid.id, true)
        store().setCanWatchLive(ProfileId("owner"), true)
        val saved = store().settings.first()
        assertTrue(saved.liveTv)
        assertEquals(setOf(kid.id), saved.locks.liveViewers)
        assertEquals(emptySet<ProfileId>(), saved.locks.cameraViewers)
        store().forgetProfile(kid.id)
        assertEquals(emptySet<ProfileId>(), store().settings.first().locks.liveViewers)
    }

    @Test
    fun cameraViewersStartEmptySurviveReloadAndLeaveWithThePerson() = runBlocking {
        assertEquals(emptySet<ProfileId>(), store().settings.first().locks.cameraViewers)
        store().setCanViewCameras(kid.id, true)
        store().setCanViewCameras(ProfileId("owner"), true)
        val locks = store().settings.first().locks
        assertEquals(setOf(kid.id), locks.cameraViewers)
        assertEquals(emptySet<ProfileId>(), locks.allowed)
        store().forgetProfile(kid.id)
        assertEquals(emptySet<ProfileId>(), store().settings.first().locks.cameraViewers)
    }

    @Test
    fun corruptFileResetsToDefaults() = runBlocking {
        val file = File(folder.root, "corrupt.preferences_pb").apply { writeBytes(byteArrayOf(1, 2, 3, 99, 100)) }
        val store = SettingsStore(
            PreferenceDataStoreFactory.create(corruptionHandler = resetOnCorruption(), produceFile = { file }),
            TemperatureUnit.FAHRENHEIT,
        )
        assertEquals(LauncherSettings(null, TemperatureUnit.FAHRENHEIT, false, AppOrder.A_TO_Z), store.settings.first())
        store.setLowEffects(true)
        assertEquals(true, store.settings.first().lowEffects)
    }

    @Test
    fun unreadableStoreEmitsDefaults() = runBlocking {
        val broken = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { throw IOException("disk") }
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                throw IOException("disk")
        }
        val store = SettingsStore(broken, TemperatureUnit.CELSIUS)
        assertEquals(LauncherSettings(null, TemperatureUnit.CELSIUS, false, AppOrder.A_TO_Z), store.settings.first())
        assertNull(store.settingsForRestore())
    }

    @Test
    fun accountChannelsArePerProfileAndSeparateFromManualOnes() = runBlocking {
        val store = store()
        store.updateProfiles { it + kid }
        store.updateYouTubeChannels(ProfileId("owner")) { listOf("UC0000000000000000000001") }
        store.setYouTubeAccountChannels(ProfileId("owner"), listOf("UC0000000000000000000002", "UC0000000000000000000003"))
        store.setYouTubeAccountChannels(kid.id, listOf("UC0000000000000000000004"))
        val settings = store.settings.first()
        assertEquals(mapOf("owner" to listOf("UC0000000000000000000001")), settings.youtubeChannels)
        assertEquals(
            mapOf("owner" to listOf("UC0000000000000000000002", "UC0000000000000000000003"), kid.id.value to listOf("UC0000000000000000000004")),
            settings.youtubeAccountChannels,
        )
        store.setYouTubeAccountChannels(kid.id, emptyList())
        assertEquals(setOf("owner"), store.settings.first().youtubeAccountChannels.keys)
    }

    @Test
    fun forgetProfileDropsItsAccountChannels() = runBlocking {
        val store = store()
        store.updateProfiles { it + kid }
        store.setYouTubeAccountChannels(ProfileId("owner"), listOf("UC0000000000000000000002"))
        store.setYouTubeAccountChannels(kid.id, listOf("UC0000000000000000000004"))
        store.forgetProfile(kid.id)
        assertEquals(setOf("owner"), store.settings.first().youtubeAccountChannels.keys)
    }

    @Test
    fun replaceAllWithoutAccountChannelsKeepsThem() = runBlocking {
        val store = store()
        store.setYouTubeAccountChannels(ProfileId("owner"), listOf("UC0000000000000000000002"))
        store.replaceAll(null, TemperatureUnit.CELSIUS, false, AppOrder.A_TO_Z, null, emptyMap(), null, emptyMap(), null, null)
        assertEquals(1, store.settings.first().youtubeAccountChannels.size)
        store.replaceAll(null, TemperatureUnit.CELSIUS, false, AppOrder.A_TO_Z, null, emptyMap(), null, emptyMap(), null, null, youtubeAccountChannels = emptyMap())
        assertEquals(emptyMap<String, List<String>>(), store.settings.first().youtubeAccountChannels)
    }

    @Test
    fun accountChannelsForAMissingProfileAreNotWritten() = runBlocking {
        val store = store()
        store.setYouTubeAccountChannels(kid.id, listOf("UC0000000000000000000004"))
        assertEquals(emptyMap<String, List<String>>(), store.settings.first().youtubeAccountChannels)
    }
}
