package com.garulf.overwatch.backup

import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.notify.NoticeTarget
import com.garulf.overwatch.notify.OwnEvent
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.settings.ui.INVALID_MESSAGE
import com.garulf.overwatch.settings.ui.TOO_NEW_MESSAGE
import com.garulf.overwatch.settings.PlexSecrets
import com.garulf.overwatch.settings.TemperatureUnit
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import com.garulf.overwatch.data.AppPref as Pref
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupManagerTest {
    private fun BackupManager.ownerImports() = this.Imports { it.tvRestoreAccess(OWNER_PROFILE, OWNER_PROFILE, null) }

    @get:Rule
    val tmp = TemporaryFolder()

    private val clock = { Instant.parse("2026-12-08T18:05:00Z") }
    private val posted = mutableListOf<OwnEvent>()
    private val store by lazy { settingsStore(dataStore(tmp.root, "s")) }
    private val secrets by lazy { secretStore(dataStore(tmp.root, "k")) }
    private val prefs = FakeAppPrefStore(listOf(AppPref("owner", "plex", true, false, 0)))
    private val folder by lazy { BackupFolder(File(tmp.root, "backups"), clock, ZoneId.of("UTC")) }
    private val manager by lazy {
        BackupManager(
            BackupService(store, secrets, prefs, FakePlayDefaultStore(), RecordingEraser(), { "tv" }, clock),
            folder, { "tv" }, io = Dispatchers.Unconfined, notices = { posted += it },
        ).ownerImports()
    }

    private fun incoming(pinned: String) = BackupCodec.encode(
        BackupFile(
            1, "2026-01-01T00:00:00Z", "other",
            LauncherSection(null, TemperatureUnit.CELSIUS, true, com.garulf.overwatch.shelf.AppOrder.A_TO_Z),
            listOf(ProfileSection("owner", listOf(AppPrefEntry(pinned, true, false, 0)))),
        ),
    )

    @Test
    fun managedUsersRejectProfileReplacementBeforeWritingChanges() = runBlocking {
        val protected = BackupManager(
            BackupService(store, secrets, prefs, FakePlayDefaultStore(), RecordingEraser(), { "tv" }, clock),
            folder, { "tv" }, profileImportAllowed = { false },
        )
        val backup = protected.exportText(includeSecrets = false)
        assertTrue(protected.ownerImports().importText(backup) is ImportResult.Invalid)
        assertTrue(folder.list().isEmpty())
    }

    @Test
    fun importAppliedPostsBackupImported() = runBlocking {
        manager.importText(incoming("youtube"))

        assertEquals(listOf(OwnEvent(NoticeFamily.BACKUP, "import", "Backup imported", null, NoticeTarget.Backup)), posted)
    }

    @Test
    fun importTooNewAndInvalidPostCantImportWithExistingCopy() = runBlocking {
        manager.importDecoded(DecodeResult.TooNew(99))
        manager.importDecoded(DecodeResult.Invalid("made-up reason"))

        assertEquals(
            listOf(
                OwnEvent(NoticeFamily.BACKUP, "import", "Can't import", TOO_NEW_MESSAGE, NoticeTarget.Backup),
                OwnEvent(NoticeFamily.BACKUP, "import", "Can't import", INVALID_MESSAGE, NoticeTarget.Backup),
            ),
            posted,
        )
    }

    @Test
    fun importWritesUndoFirst() = runBlocking {
        val result = manager.importText(incoming("youtube"))

        val undoName = (result as ImportResult.Applied).undoFile
        val undo = BackupCodec.decode(folder.read(undoName)) as DecodeResult.Ok
        assertEquals(listOf("plex"), undo.backup.profiles.single().apps.map { it.packageName })
        assertEquals(listOf("youtube"), prefs.prefs.map { it.packageName })
        assertEquals(TemperatureUnit.CELSIUS, store.settings.first().unit)
        assertNull(undo.backup.secrets)
    }

    @Test
    fun undoCarriesSecretsOnlyWhenTheFileDoes() = runBlocking {
        secrets.setPlex(PlexSecrets("test-account-token", "test-server-token"))
        val withSecrets = BackupCodec.encode(
            (BackupCodec.decode(incoming("youtube")) as DecodeResult.Ok).backup.copy(secrets = SecretsSection("a", "b")),
        )
        val result = manager.importText(withSecrets) as ImportResult.Applied
        val undo = BackupCodec.decode(folder.read(result.undoFile)) as DecodeResult.Ok
        assertEquals("test-server-token", undo.backup.secrets?.plexServerToken)
    }

    @Test
    fun importTooNewChangesNothing() = runBlocking {
        val tooNew = incoming("youtube").replace("\"schemaVersion\": 1", "\"schemaVersion\": ${BACKUP_SCHEMA_VERSION + 1}")
        assertEquals(ImportResult.TooNew(BACKUP_SCHEMA_VERSION + 1), manager.importText(tooNew))
        assertEquals(listOf("plex"), prefs.prefs.map { it.packageName })
        assertTrue(folder.list().isEmpty())
    }

    private class CountingDispatcher : CoroutineDispatcher() {
        val dispatches = AtomicInteger()
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            dispatches.incrementAndGet()
            block.run()
        }
    }

    private class SlowPrefStore : AppPrefStore {
        var replaced = false
        override suspend fun all(): List<Pref> = emptyList()
        override suspend fun replaceProfile(profileId: String, prefs: List<Pref>) {
            delay(100)
            replaced = true
        }
    }

    @Test
    fun encodingAndDecodingRunOnTheCodecDispatcher() = runBlocking {
        val codec = CountingDispatcher()
        val manager = BackupManager(
            BackupService(store, secrets, prefs, FakePlayDefaultStore(), RecordingEraser(), { "tv" }, clock), folder, { "tv" },
            io = Dispatchers.Unconfined, codec = codec,
        )
        manager.exportText(includeSecrets = false)
        val afterExport = codec.dispatches.get()
        manager.ownerImports().preview(incoming("youtube"))
        assertTrue(afterExport > 0)
        assertTrue(codec.dispatches.get() > afterExport)
    }

    @Test
    fun importDecodedAppliesAnAlreadyDecodedBackup() = runBlocking {
        val decoded = manager.preview(incoming("youtube"))
        assertTrue(manager.importDecoded(decoded) is ImportResult.Applied)
        assertEquals(listOf("youtube"), prefs.prefs.map { it.packageName })
    }

    @Test
    fun cancellingTheCallerDoesNotAbandonAHalfAppliedImport() = runBlocking {
        val slow = SlowPrefStore()
        val manager = BackupManager(
            BackupService(store, secrets, slow, FakePlayDefaultStore(), RecordingEraser(), { "tv" }, clock), folder, { "tv" },
            io = Dispatchers.Unconfined, codec = Dispatchers.Unconfined,
        )
        val job = launch(Dispatchers.Default) { manager.ownerImports().importText(incoming("youtube")) }
        while (store.settings.first().unit != TemperatureUnit.CELSIUS) delay(5)
        job.cancel()
        job.join()
        assertTrue(slow.replaced)
    }
}
