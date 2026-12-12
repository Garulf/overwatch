package com.garulf.overwatch.backup

import com.garulf.overwatch.notify.NoticePoster
import com.garulf.overwatch.notify.importAppliedEvent
import com.garulf.overwatch.notify.importInvalidEvent
import com.garulf.overwatch.notify.importTooNewEvent
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

sealed interface ImportResult {
    data class Applied(val undoFile: String) : ImportResult
    data class TooNew(val version: Int) : ImportResult
    data class Invalid(val reason: String) : ImportResult
}

class BackupManager(
    private val service: BackupService,
    private val folder: BackupFolder,
    private val deviceName: () -> String,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val codec: CoroutineDispatcher = Dispatchers.Default,
    private val notices: NoticePoster = NoticePoster.None,
    private val profileImportAllowed: () -> Boolean = { true },
) {
    val folderPath: String get() = folder.dir.path

    fun exportFileName(): String = folder.exportName(deviceName())

    suspend fun exportText(includeSecrets: Boolean): String =
        encode(service.snapshot(includeSecrets))

    suspend fun exportToFolder(includeSecrets: Boolean): File {
        val text = exportText(includeSecrets)
        return withContext(io) { folder.write(folder.exportName(deviceName()), text) }
    }

    private suspend fun encode(backup: BackupFile): String = withContext(codec) { BackupCodec.encode(backup) }

    suspend fun preview(text: String): DecodeResult = withContext(codec) { BackupCodec.decode(text) }

    suspend fun listBackups(): List<BackupEntry> = withContext(io) { folder.list() }

    suspend fun previewFile(name: String): DecodeResult = preview(withContext(io) { folder.read(name) })

    suspend fun importFile(name: String): ImportResult = importText(withContext(io) { folder.read(name) })

    suspend fun importText(text: String): ImportResult = importDecoded(preview(text))

    suspend fun importDecoded(decoded: DecodeResult): ImportResult =
        applyDecoded(decoded).also { notices.post(it.toEvent()) }

    private suspend fun applyDecoded(decoded: DecodeResult): ImportResult {
        if (decoded is DecodeResult.Ok && decoded.backup.schemaVersion >= 5 && !profileImportAllowed()) {
            return ImportResult.Invalid("Profile imports are unavailable while using separate Android users.")
        }
        return when (decoded) {
            is DecodeResult.TooNew -> ImportResult.TooNew(decoded.version)
            is DecodeResult.Invalid -> ImportResult.Invalid(decoded.reason)
            is DecodeResult.Ok -> {
                val undo = encode(service.snapshot(includeSecrets = decoded.backup.secrets != null))
                val undoName = withContext(io) { folder.beforeImportName().also { folder.write(it, undo) } }
                withContext(NonCancellable) { service.apply(decoded.backup) }
                ImportResult.Applied(undoName)
            }
        }
    }
}

private fun ImportResult.toEvent() = when (this) {
    is ImportResult.Applied -> importAppliedEvent()
    is ImportResult.TooNew -> importTooNewEvent()
    is ImportResult.Invalid -> importInvalidEvent()
}
