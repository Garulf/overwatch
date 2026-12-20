package com.garulf.overwatch.backup

import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class BackupEntry(val name: String, val modifiedAt: Long, val size: Long)

private const val BEFORE_IMPORT_PREFIX = "overwatch-before-import-"
private const val KEPT_BEFORE_IMPORT_FILES = 10

class BackupFolder(
    val dir: File,
    private val clock: () -> Instant,
    private val zone: ZoneId,
) {
    private val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm").withZone(zone)

    fun exportName(device: String): String {
        val safe = device.lowercase().replace(Regex("[^a-z0-9-]"), "-")
        return "overwatch-backup-$safe-${stamp.format(clock())}.json"
    }

    fun beforeImportName(): String {
        val base = BEFORE_IMPORT_PREFIX + stamp.format(clock())
        return generateSequence(1) { it + 1 }
            .map { if (it == 1) "$base.json" else "$base-$it.json" }
            .first { !File(dir, it).exists() }
    }

    fun write(name: String, text: String): File {
        dir.mkdirs()
        val file = File(dir, plainName(name))
        file.writeText(text)
        if (name.startsWith(BEFORE_IMPORT_PREFIX)) pruneBeforeImportFiles(keep = file)
        return file
    }

    fun list(): List<BackupEntry> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }.orEmpty()
            .map { BackupEntry(it.name, it.lastModified(), it.length()) }
            .sortedWith(compareByDescending<BackupEntry> { it.modifiedAt }.thenByDescending { it.name })

    internal fun remove(entry: BackupEntry): Boolean {
        if (!entry.name.startsWith("overwatch-backup-") && !entry.name.startsWith(BEFORE_IMPORT_PREFIX)) return false
        if (entry !in list()) return false
        return File(dir, plainName(entry.name)).delete()
    }

    fun read(name: String): String = File(dir, plainName(name)).readText()

    private fun plainName(name: String): String {
        require(name == File(name).name) { "not a plain file name: $name" }
        return name
    }

    private fun pruneBeforeImportFiles(keep: File) {
        dir.listFiles { f -> f.name.startsWith(BEFORE_IMPORT_PREFIX) && f.name.endsWith(".json") && f != keep }.orEmpty()
            .sortedByDescending { it.lastModified() }
            .drop(KEPT_BEFORE_IMPORT_FILES - 1)
            .forEach { it.delete() }
    }
}
