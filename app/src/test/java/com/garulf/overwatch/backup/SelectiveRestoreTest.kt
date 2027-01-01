package com.garulf.overwatch.backup

import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.PlayDefaultEntity
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.games.SteamArtPin
import com.garulf.overwatch.games.SteamArtPinStore
import com.garulf.overwatch.plex.PlexServerConfig
import com.garulf.overwatch.plex.play.PlayDefaultEntry
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PlexUserLink
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.remote.Binding
import com.garulf.overwatch.remote.RemoteAction
import com.garulf.overwatch.remote.RemoteBindingStore
import com.garulf.overwatch.remote.RemoteBindings
import com.garulf.overwatch.remote.RemoteButton
import com.garulf.overwatch.remote.RemoteKey
import com.garulf.overwatch.remote.RemoteModel
import com.garulf.overwatch.settings.PlexSecrets
import com.garulf.overwatch.settings.SettingsArea
import com.garulf.overwatch.settings.SettingsLocks
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shelf.AppOrder
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SelectiveRestoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val clock = { Instant.parse("2026-12-08T18:05:00Z") }
    private val store by lazy { settingsStore(dataStore(tmp.root, "settings")) }
    private val secrets by lazy { secretStore(dataStore(tmp.root, "keys")) }
    private val folder by lazy { BackupFolder(File(tmp.root, "backups"), clock, ZoneId.of("UTC")) }
    private val kid = OWNER_SEED.copy(id = ProfileId("p00000001"), name = "Kid")
    private val other = "p00000002"
    private val prefs = FakeAppPrefStore(listOf(AppPref(kid.id.value, "kid.app", true, false, 0)))
    private val defaults = FakePlayDefaultStore(listOf(PlayDefaultEntity(kid.id.value, "movie", "RESUME")))
    private val eraser = RecordingEraser()
    private val remote = object : RemoteBindingStore {
        var buttons = RemoteBindings()
        override fun snapshot() = buttons
        override fun applySync(before: RemoteBindings, after: RemoteBindings) {
            assertEquals(buttons, before)
            buttons = after
        }
    }
    private val pins = object : SteamArtPinStore {
        var values = emptyList<SteamArtPin>()
        override suspend fun pins() = values
        override suspend fun replacePins(pins: List<SteamArtPin>) { values = pins }
    }
    private val service by lazy { BackupService(store, secrets, prefs, defaults, eraser, { "TV" }, clock, pins, remote) }
    private var profilesAllowed = true
    private var mainUserLock = false
    private var active: ProfileId? = OWNER_SEED.id
    private var verifiedOwnerHash: String? = null
    private val backups by lazy {
        BackupManager(service, folder, { "TV" }, profileImportAllowed = { profilesAllowed }, mainUserLock = { mainUserLock })
    }
    private val manager by lazy { backups.Imports { it.tvRestoreAccess(OWNER_SEED.id, active, verifiedOwnerHash) } }
    private val kidImports by lazy { backups.Imports { it.tvRestoreAccess(kid.id, active, verifiedOwnerHash) } }
    private val button = Binding(RemoteModel.ONN, RemoteButton.HOME, RemoteKey("", 3, 0), RemoteAction.MENU)
    private val server = PlexServerConfig("local", "Local", listOf("http://local"), null)
    private val plex = PlexSecrets("local-account", "local-token")
    private val host = GameHostConfig("192.168.1.20")
    private val steamId = "76561198000000001"
    private val manual = "UC0000000000000000000001"
    private val originalOwner = OWNER_SEED.copy(plexUser = PlexUserLink(5, "local", "Local", false))
    private val backup = BackupFile(
        BACKUP_SCHEMA_VERSION, clock().toString(), "Source",
        LauncherSection(
            null, TemperatureUnit.CELSIUS, true, AppOrder.MOST_USED, uiScale = 110, autoUiScale = false,
            uiSounds = false, showToasts = false, builtInPlexPlayer = true, tvSyncEnabled = false, lockedAreas = emptyList(),
        ),
        listOf(
            ProfileSection(
                "owner", listOf(AppPrefEntry("new.app", true, false, 0)), listOf(PlayDefaultEntry("new", "RESUME")),
                steamId = steamId, youtubeChannels = listOf(manual), name = "New owner",
                plexUser = PlexUserLink(10, "incoming", "Incoming", true), youtubeAccountChannels = listOf(manual),
            ),
            ProfileSection(other, listOf(AppPrefEntry("other.app", true, false, 0)), name = "Unknown"),
        ),
        integrations = IntegrationsSection(server.copy(machineId = "incoming"), host),
        secrets = SecretsSection("incoming-account", "incoming-token"),
        remote = RemoteSection(RemoteBindings(listOf(button), true, mapOf(other to listOf(button)))),
    )

    private suspend fun seed() {
        store.updateProfiles { listOf(originalOwner, kid) }
        store.setCanChangeSettings(kid.id, true)
        store.setPlexServer(server)
        secrets.setPlex(plex)
    }

    private suspend fun restore(vararg categories: RestoreCategory, file: BackupFile = backup): ImportResult {
        val decoded = manager.preview(BackupCodec.encode(file)) as DecodeResult.Ok
        return manager.restore(RestoreRequest(decoded, RestoreSelection.Only(categories.toSet())))
    }

    private suspend fun openBackupForKid() {
        active = kid.id
        store.updateProfiles { listOf(originalOwner.copy(pinHash = "owner-pin"), kid) }
        store.replaceLocks(SettingsLocks(locked = emptySet()))
    }

    @Test
    fun backupAndLockedSettingsGrantsNeverAuthorizeOwnerChanges() = runBlocking {
        openBackupForKid()
        val before = service.snapshot(true)
        val text = BackupCodec.encode(backup)
        for (trusted in listOf(false, true)) {
            store.setCanChangeSettings(kid.id, trusted)
            val preview = kidImports.preview(text) as DecodeResult.Ok
            assertTrue(preview.options.fullUnavailable!!.contains("owner"))
            assertEquals(RestoreSelection.Only(emptySet()), preview.options.initial)
            assertTrue(kidImports.restore(RestoreRequest(preview, RestoreSelection.Full)) is ImportResult.Invalid)
            for (category in listOf(RestoreCategory.PROFILES, RestoreCategory.REMOTE)) {
                val choice = RestoreSelection.Only(setOf(category, RestoreCategory.NOTIFICATIONS))
                assertTrue(kidImports.restore(RestoreRequest(preview, choice)) is ImportResult.Invalid)
            }
        }
        store.setCanChangeSettings(kid.id, false)
        assertEquals(before, service.snapshot(true))
        assertTrue(folder.list().isEmpty())
        assertTrue(eraser.erased.isEmpty())
    }

    @Test
    fun everyAreaIsCheckedAgainAtConfirmationIncludingBothAppearanceLocks() = runBlocking {
        openBackupForKid()
        val text = BackupCodec.encode(backup)
        for ((area, category) in listOf(
            SettingsArea.BACKUP to RestoreCategory.HOME,
            SettingsArea.HOME_ROWS to RestoreCategory.HOME,
            SettingsArea.INTEGRATIONS to RestoreCategory.INTEGRATIONS,
            SettingsArea.DISPLAY to RestoreCategory.APPEARANCE,
            SettingsArea.APPEARANCE to RestoreCategory.APPEARANCE,
            SettingsArea.NOTIFICATIONS to RestoreCategory.NOTIFICATIONS,
            SettingsArea.DEVICE to RestoreCategory.REMOTE,
        )) {
            val preview = kidImports.preview(text) as DecodeResult.Ok
            store.setAreaLocked(area, true)
            val choice = RestoreSelection.Only(setOf(category))
            val locked = kidImports.preview(text) as DecodeResult.Ok
            assertTrue(locked.options.refusal(choice)!!.contains(area.label))
            if (area == SettingsArea.INTEGRATIONS || area == SettingsArea.BACKUP) {
                assertTrue(kidImports.channelImportRefusal()!!.contains(area.label))
            } else {
                assertNull(kidImports.channelImportRefusal())
            }
            assertTrue(kidImports.restore(RestoreRequest(preview, choice)) is ImportResult.Invalid)
            store.setAreaLocked(area, false)
        }
        assertTrue(folder.list().isEmpty())
    }

    @Test
    fun unlockedCategoriesOnlyEditTheActivePersonsData() = runBlocking {
        openBackupForKid()
        store.replaceLocks(SettingsLocks(allowed = setOf(kid.id)))
        val file = backup.copy(profiles = backup.profiles + backup.profiles.first().copy(id = kid.id.value))
        val choice = RestoreSelection.Only(setOf(RestoreCategory.HOME, RestoreCategory.INTEGRATIONS))
        val preview = kidImports.preview(BackupCodec.encode(file)) as DecodeResult.Ok
        assertTrue(preview.options.categories.single { it.category == RestoreCategory.HOME }.detail.contains("active profile only"))
        assertTrue(kidImports.restore(RestoreRequest(preview, choice)) is ImportResult.Applied)
        assertEquals(listOf(kid.id.value), prefs.prefs.map { it.profileId })
        assertEquals(listOf("new.app"), prefs.prefs.map { it.packageName })
        assertEquals(listOf(kid.id.value), defaults.defaults.map { it.profileId })
        assertEquals(mapOf(kid.id.value to steamId), store.settings.first().steamIds)
        assertEquals(mapOf(kid.id.value to listOf(manual)), store.settings.first().youtubeChannels)
    }

    @Test
    fun switchingProfilesOrLosingTheTvPinUnlockInvalidatesThePreview() = runBlocking {
        openBackupForKid()
        val text = BackupCodec.encode(backup)
        verifiedOwnerHash = "owner-pin"
        val preview = kidImports.preview(text) as DecodeResult.Ok
        val choice = RestoreSelection.Only(setOf(RestoreCategory.PROFILES))
        assertNull(preview.options.refusal(choice))
        assertTrue(preview.options.fullUnavailable!!.contains("remote"))
        assertTrue(kidImports.importText(text, RestoreSelection.Only(setOf(RestoreCategory.REMOTE))) is ImportResult.Invalid)
        verifiedOwnerHash = null
        assertTrue(kidImports.restore(RestoreRequest(preview, choice)) is ImportResult.Invalid)
        verifiedOwnerHash = "owner-pin"
        store.updateProfiles { listOf(originalOwner.copy(pinHash = "changed"), kid) }
        assertTrue(kidImports.restore(RestoreRequest(preview, choice)) is ImportResult.Invalid)
        active = OWNER_SEED.id
        assertTrue(kidImports.restore(RestoreRequest(preview, choice)) is ImportResult.Invalid)
        assertTrue(folder.list().isEmpty())
    }

    @Test
    fun enteringGuestInvalidatesBothTvAndPhoneRestorePreviews() = runBlocking {
        val phone = backups.Imports { it.phoneRestoreAccess(active, pinUnlocked = true) }
        val text = BackupCodec.encode(backup)
        val tvPreview = manager.preview(text) as DecodeResult.Ok
        val phonePreview = phone.preview(text) as DecodeResult.Ok
        val choice = RestoreSelection.Only(setOf(RestoreCategory.NOTIFICATIONS))
        assertNull(tvPreview.options.refusal(choice))
        assertNull(phonePreview.options.refusal(choice))

        active = null
        assertTrue(manager.restore(RestoreRequest(tvPreview, choice)) is ImportResult.Invalid)
        assertTrue(phone.restore(RestoreRequest(phonePreview, choice)) is ImportResult.Invalid)
        assertTrue(folder.list().isEmpty())
    }

    @Test
    fun phoneNeedsItsOwnUnlockEvenWhenTheActiveProfileIsOwnerOrTrusted() = runBlocking {
        openBackupForKid()
        store.replaceLocks(SettingsLocks(locked = setOf(SettingsArea.DISPLAY), allowed = setOf(kid.id)))
        var unlocked = false
        val phone = backups.Imports { it.phoneRestoreAccess(active, unlocked) }
        val text = BackupCodec.encode(backup)
        for (person in listOf(OWNER_SEED.id, kid.id)) {
            active = person
            val preview = phone.preview(text) as DecodeResult.Ok
            assertTrue(preview.options.fullUnavailable!!.contains("owner"))
            for (category in listOf(RestoreCategory.APPEARANCE, RestoreCategory.PROFILES, RestoreCategory.REMOTE)) {
                assertTrue(phone.restore(RestoreRequest(preview, RestoreSelection.Only(setOf(category)))) is ImportResult.Invalid)
            }
        }
        unlocked = true
        val preview = phone.preview(text) as DecodeResult.Ok
        assertNull(preview.options.fullUnavailable)
        assertTrue(preview.options.fullDetail.contains("Undo can't recover"))
        unlocked = false
        assertTrue(phone.restore(RestoreRequest(preview, RestoreSelection.Full)) is ImportResult.Invalid)
        assertTrue(folder.list().isEmpty())
        unlocked = true
        assertTrue(phone.restore(RestoreRequest(preview, RestoreSelection.Full)) is ImportResult.Applied)
    }

    @Test
    fun secondaryUserCannotImportSharedSettingsWhenManagedByTheMainUser() = runBlocking {
        profilesAllowed = false
        val preview = manager.preview(BackupCodec.encode(backup)) as DecodeResult.Ok
        mainUserLock = true
        val choice = RestoreSelection.Only(setOf(RestoreCategory.NOTIFICATIONS))
        assertTrue(manager.restore(RestoreRequest(preview, choice)) is ImportResult.Invalid)
        val locked = manager.preview(BackupCodec.encode(backup)) as DecodeResult.Ok
        assertTrue(locked.options.categories.all { it.unavailable!!.contains("main Android user") })
        assertTrue(folder.list().isEmpty())
    }

    @Test
    fun displayAndNotificationsHaveScopedUndoWithoutCredentials() = runBlocking {
        seed()
        val before = service.snapshot(true)
        val result = restore(RestoreCategory.APPEARANCE, RestoreCategory.NOTIFICATIONS) as ImportResult.Applied
        assertEquals(
            before.copy(launcher = before.launcher.copy(lowEffects = true, uiScale = 110, autoUiScale = false, uiSounds = false, showToasts = false)),
            service.snapshot(true),
        )
        val undo = manager.previewFile(result.undoFile) as DecodeResult.Ok
        assertNull(undo.backup.secrets)
        assertEquals(RestoreSelection.Only(setOf(RestoreCategory.APPEARANCE, RestoreCategory.NOTIFICATIONS)), undo.options.initial)
        store.setAppsOrder(AppOrder.MOST_USED)
        assertTrue(manager.importFile(result.undoFile) is ImportResult.Applied)
        assertEquals(before.copy(launcher = before.launcher.copy(appsOrder = AppOrder.MOST_USED)), service.snapshot(true))
        assertTrue(eraser.erased.isEmpty())
    }

    @Test
    fun homeTouchesMatchingIdsOnlyAndDoesNotReplaceProfiles() = runBlocking {
        seed()
        val before = store.settings.first()
        val art = listOf(SteamArtPin("Example", 42))
        restore(RestoreCategory.HOME, file = backup.copy(steamArtPins = art))
        assertEquals(art, pins.values)
        assertEquals(before.copy(appsOrder = AppOrder.MOST_USED), store.settings.first())
        assertEquals(listOf("kid.app", "new.app"), prefs.prefs.map { it.packageName })
        assertEquals(listOf("movie", "new"), defaults.defaults.map { it.itemKey })
        assertEquals(plex, secrets.plex.first())
        assertTrue(eraser.erased.isEmpty())
    }

    @Test
    fun integrationsKeepThePlexDestinationAndAccountDataTogether() = runBlocking {
        seed()
        val before = store.settings.first()
        restore(RestoreCategory.INTEGRATIONS)
        assertEquals(
            before.copy(
                unit = TemperatureUnit.CELSIUS, gameHost = host, builtInPlexPlayer = true,
                steamIds = mapOf("owner" to steamId), youtubeChannels = mapOf("owner" to listOf(manual)),
            ),
            store.settings.first(),
        )
        assertEquals(plex, secrets.plex.first())
        assertTrue(store.tvSyncEnabled.first())
    }

    @Test
    fun liveTvAccessReturnsWithProfilesOnly() = runBlocking {
        seed()
        store.setCanWatchLive(kid.id, true)
        val saved = service.snapshot(false)
        store.setCanWatchLive(kid.id, false)
        restore(RestoreCategory.INTEGRATIONS, file = saved)
        assertTrue(store.settings.first().locks.liveViewers.isEmpty())
        restore(RestoreCategory.PROFILES, file = saved)
        assertEquals(setOf(kid.id), store.settings.first().locks.liveViewers)
    }

    @Test
    fun onlyTheOwnerCanRestoreTheLiveTvSwitch() = runBlocking {
        seed()
        store.setLiveTv(true)
        val saved = service.snapshot(false)
        store.setLiveTv(false)
        val integrations = RestoreSelection.Only(setOf(RestoreCategory.INTEGRATIONS))
        service.apply(saved, integrations, personalOnly = kid.id.value)
        assertFalse(store.settings.first().liveTv)
        service.apply(saved, integrations)
        assertTrue(store.settings.first().liveTv)
    }

    @Test
    fun cameraAccessReturnsWithProfilesOnly() = runBlocking {
        seed()
        store.setCanViewCameras(kid.id, true)
        val saved = service.snapshot(false)
        store.setCanViewCameras(kid.id, false)
        restore(RestoreCategory.NOTIFICATIONS, file = saved)
        assertTrue(store.settings.first().locks.cameraViewers.isEmpty())
        restore(RestoreCategory.PROFILES, file = saved)
        assertEquals(setOf(kid.id), store.settings.first().locks.cameraViewers)
    }

    @Test
    fun profileEditsKeepMembershipLinksOtherGrantsAndSecrets() = runBlocking {
        seed()
        restore(RestoreCategory.PROFILES)
        val current = store.settings.first()
        assertEquals(listOf(originalOwner.copy(name = "New owner"), kid), current.profiles)
        assertEquals(setOf(kid.id), current.locks.allowed)
        assertTrue(current.locks.locked.isEmpty())
        assertEquals(plex, secrets.plex.first())
        assertTrue(eraser.erased.isEmpty())
    }

    @Test
    fun separateUsersCanImportSharedSettingsOnlyEvenFromAFileWithSecrets() = runBlocking {
        seed()
        profilesAllowed = false
        val before = service.snapshot(true)
        val decoded = manager.preview(BackupCodec.encode(backup)) as DecodeResult.Ok
        assertTrue(decoded.options.fullUnavailable!!.contains("Android users"))
        assertTrue(decoded.options.categories.single { it.category == RestoreCategory.PROFILES }.unavailable!!.contains("Android users"))
        assertTrue(restore(RestoreCategory.PROFILES, RestoreCategory.APPEARANCE) is ImportResult.Invalid)
        assertTrue(manager.importText(BackupCodec.encode(backup.copy(schemaVersion = 4))) is ImportResult.Invalid)
        assertTrue(folder.list().isEmpty())
        assertEquals(before, service.snapshot(true))
        val result = restore(RestoreCategory.INTEGRATIONS, RestoreCategory.HOME, RestoreCategory.APPEARANCE) as ImportResult.Applied
        val after = service.snapshot(true)
        assertTrue(after.launcher.lowEffects)
        assertEquals(AppOrder.MOST_USED, after.launcher.appsOrder)
        assertEquals(host, after.integrations.gameHost)
        assertEquals(before.integrations.plex, after.integrations.plex)
        assertEquals(before.profiles, after.profiles)
        assertEquals(before.secrets, after.secrets)
        assertEquals(before.launcher.lockedAreas, after.launcher.lockedAreas)
        assertTrue(eraser.erased.isEmpty())
        assertTrue(manager.importFile(result.undoFile) is ImportResult.Applied)
        assertEquals(before, service.snapshot(true))
    }

    @Test
    fun unavailableEmptyAndStaleSelectionsNeverWriteAnUndoFile() = runBlocking {
        val decoded = manager.preview(BackupCodec.encode(backup)) as DecodeResult.Ok
        assertTrue(restore() is ImportResult.Invalid)
        assertTrue(restore(RestoreCategory.REMOTE, file = backup.copy(remote = null)) is ImportResult.Invalid)
        assertTrue(restore(RestoreCategory.PROFILES, file = backup.copy(schemaVersion = 4)) is ImportResult.Invalid)
        assertTrue(restore(RestoreCategory.NOTIFICATIONS, file = backup.copy(launcher = backup.launcher.copy(showToasts = null))) is ImportResult.Invalid)
        profilesAllowed = false
        assertTrue(manager.restore(RestoreRequest(decoded, RestoreSelection.Full)) is ImportResult.Invalid)
        assertTrue(manager.restore(RestoreRequest(decoded, RestoreSelection.Only(setOf(RestoreCategory.HOME)))) is ImportResult.Invalid)
        assertTrue(folder.list().isEmpty())
        assertFalse(store.settings.first().lowEffects)
    }

    @Test
    fun portableButtonsRoundTripAndOnlyReplaceMatchingLayers() = runBlocking {
        seed()
        val local = RemoteBindings(overrides = mapOf(kid.id.value to listOf(button)))
        remote.buttons = local
        val before = store.settings.first()
        val result = restore(RestoreCategory.REMOTE) as ImportResult.Applied
        assertEquals(local.copy(owner = listOf(button), allowOverrides = true), remote.buttons)
        assertEquals(before, store.settings.first())
        val undo = manager.previewFile(result.undoFile) as DecodeResult.Ok
        manager.restore(RestoreRequest(undo, undo.options.initial))
        assertEquals(local, remote.buttons)
        manager.importText(BackupCodec.encode(backup.copy(remote = null)))
        assertEquals(local, remote.buttons)
        manager.importText(BackupCodec.encode(backup))
        assertEquals(backup.remote!!.buttons, remote.buttons)
    }

    @Test
    fun invalidOrDeviceSpecificBindingsAreRefusedBeforeImport() {
        for (invalid in listOf(button.copy(key = RemoteKey("device", 3, 0)), button.copy(action = RemoteAction.OPEN_APP))) {
            val file = backup.copy(remote = RemoteSection(RemoteBindings(listOf(invalid))))
            assertTrue(BackupCodec.decode(BackupCodec.encode(file)) is DecodeResult.Invalid)
        }
    }
}
