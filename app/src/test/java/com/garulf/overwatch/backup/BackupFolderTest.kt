package com.garulf.overwatch.backup

import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupFolderTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val zone = ZoneId.of("America/Chicago")
    private var now: Instant = LocalDateTime.of(2026, 12, 8, 18, 5).atZone(zone).toInstant()

    private fun folder() = BackupFolder(File(tmp.root, "backups"), { now }, zone)

    @Test
    fun exportNameSanitizesDevice() {
        assertEquals(
            "overwatch-backup-googletv0206-bedroom--20261208-1805.json",
            folder().exportName("GoogleTV0206 Bedroom!"),
        )
    }

    @Test
    fun listNewestFirstJsonOnly() {
        val folder = folder()
        folder.write("old.json", "{}").setLastModified(1_000)
        folder.write("new.json", "{}").setLastModified(2_000)
        folder.write("notes.txt", "x").setLastModified(3_000)
        assertEquals(listOf("new.json", "old.json"), folder.list().map { it.name })
    }

    @Test
    fun keepsTenBeforeImportFiles() {
        val folder = folder()
        repeat(12) { minute ->
            now = now.plusSeconds(60L * minute)
            folder.write(folder.beforeImportName(), "{}").setLastModified(1_000L + minute)
        }
        val names = folder.list().map { it.name }
        assertEquals(10, names.size)
        assertEquals(10, names.toSet().size)
        assertEquals(false, names.any { it == "overwatch-before-import-20261208-1805.json" })
    }

    @Test
    fun beforeImportNamesDoNotCollideWithinAMinute() {
        val folder = folder()
        folder.write(folder.beforeImportName(), "{}")
        assertEquals("overwatch-before-import-20261208-1805-2.json", folder.beforeImportName())
    }

    private fun seed(folder: BackupFolder, name: String, modified: Long) {
        folder.dir.mkdirs()
        File(folder.dir, name).apply { writeText("{}") }.setLastModified(modified)
    }

    @Test
    fun pruneUsesModifiedTimeNotNameOrder() {
        val folder = folder()
        val base = "overwatch-before-import-20261208-1805"
        seed(folder, "$base.json", 1_000)
        (2..11).forEach { seed(folder, "$base-$it.json", 1_000L + it) }
        folder.write(folder.beforeImportName(), "{}")
        val names = folder.list().map { it.name }.toSet()
        assertEquals(10, names.size)
        assertEquals(false, "$base.json" in names)
        assertEquals(false, "$base-2.json" in names)
        assertEquals(true, "$base-10.json" in names)
        assertEquals(true, "$base-11.json" in names)
    }

    @Test
    fun pruneNeverDeletesTheFileJustWrittenEvenWithAnEarlierClock() {
        val folder = folder()
        repeat(10) { seed(folder, "overwatch-before-import-20271231-2359-${it + 2}.json", 1_000L + it) }
        val fresh = folder.beforeImportName()
        folder.write(fresh, "{}")
        val names = folder.list().map { it.name }
        assertEquals(10, names.size)
        assertEquals(true, fresh in names)
    }
}
