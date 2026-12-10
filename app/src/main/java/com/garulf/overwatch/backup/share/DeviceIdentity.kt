package com.garulf.overwatch.backup.share

import java.io.File
import java.security.SecureRandom

/** Lives in noBackupFilesDir so it never travels in a backup: a restored TV must not claim another's id. */
class DeviceIdentity(private val file: File, private val random: SecureRandom) {
    private var cached: String? = null

    @Synchronized
    fun id(): String = cached ?: (readStored() ?: create()).also { cached = it }

    private fun readStored(): String? =
        runCatching { file.readText().trim() }.getOrNull()?.takeIf { ID_FORMAT.matches(it) }

    private fun create(): String {
        val bytes = ByteArray(8).also(random::nextBytes)
        val id = bytes.joinToString("") { "%02x".format(it) }
        file.parentFile?.mkdirs()
        file.writeText(id)
        return id
    }

    private companion object {
        val ID_FORMAT = Regex("[0-9a-f]{16}")
    }
}
