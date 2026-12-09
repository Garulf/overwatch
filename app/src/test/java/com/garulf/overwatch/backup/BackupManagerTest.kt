package com.garulf.overwatch.backup

import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.settings.TemperatureUnit
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupManagerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val clock = { Instant.parse("2026-12-08T18:05:00Z") }
    private val store by lazy { settingsStore(dataStore(tmp.root, "s")) }
    private val prefs = FakeAppPrefStore(listOf(AppPref("owner", "plex", true, false, 0)))
    private val folder by lazy { BackupFolder(File(tmp.root, "backups"), clock, ZoneId.of("UTC")) }
    private val manager by lazy {
        BackupManager(BackupService(store, prefs, { "tv" }, clock), folder, { "tv" }, io = kotlinx.coroutines.Dispatchers.Unconfined)
    }

    private fun incoming(pinned: String) = BackupCodec.encode(
        BackupFile(
            1, "2026-01-01T00:00:00Z", "other",
            LauncherSection(null, TemperatureUnit.CELSIUS, true, com.garulf.overwatch.shelf.AppOrder.A_TO_Z),
            listOf(ProfileSection("owner", listOf(AppPrefEntry(pinned, true, false, 0)))),
        ),
    )

    @Test
    fun importWritesUndoFirst() = runBlocking {
        val result = manager.importText(incoming("youtube"))

        val undoName = (result as ImportResult.Applied).undoFile
        val undo = BackupCodec.decode(folder.read(undoName)) as DecodeResult.Ok
        assertEquals(listOf("plex"), undo.backup.profiles.single().apps.map { it.packageName })
        assertEquals(listOf("youtube"), prefs.prefs.map { it.packageName })
        assertEquals(TemperatureUnit.CELSIUS, store.settings.first().unit)
        assertTrue(undo.backup.secrets != null)
    }

    @Test
    fun importTooNewChangesNothing() = runBlocking {
        val tooNew = incoming("youtube").replace("\"schemaVersion\": 1", "\"schemaVersion\": 2")
        assertEquals(ImportResult.TooNew(2), manager.importText(tooNew))
        assertEquals(listOf("plex"), prefs.prefs.map { it.packageName })
        assertTrue(folder.list().isEmpty())
    }
}
