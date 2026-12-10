package com.garulf.overwatch.backup

import com.garulf.overwatch.profile.isPinHash
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive

sealed interface DecodeResult {
    data class Ok(val backup: BackupFile) : DecodeResult
    data class TooNew(val version: Int) : DecodeResult
    data class Invalid(val reason: String) : DecodeResult
}

object BackupCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    fun encode(backup: BackupFile): String = json.encodeToString(BackupFile.serializer(), backup)

    fun decode(text: String): DecodeResult = try {
        val root = json.parseToJsonElement(text) as? JsonObject
            ?: return DecodeResult.Invalid("not a JSON object")
        val version = root["schemaVersion"]?.jsonPrimitive?.int
            ?: return DecodeResult.Invalid("missing schemaVersion")
        when {
            version > BACKUP_SCHEMA_VERSION -> DecodeResult.TooNew(version)
            version < 1 -> DecodeResult.Invalid("bad schemaVersion $version")
            else -> {
                val backup = json.decodeFromJsonElement(BackupFile.serializer(), root)
                if (backup.hasBadPinHash()) DecodeResult.Invalid("bad PIN hash") else DecodeResult.Ok(backup)
            }
        }
    } catch (e: Exception) {
        DecodeResult.Invalid(e.message ?: "unreadable")
    }
}

private fun BackupFile.hasBadPinHash(): Boolean =
    schemaVersion >= 5 && profiles.any { section -> section.pinHash?.let { !isPinHash(it) } == true }
