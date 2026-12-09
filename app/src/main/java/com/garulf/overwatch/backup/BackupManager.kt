package com.garulf.overwatch.backup

import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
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
) {
    val folderPath: String get() = folder.dir.path

    fun exportFileName(): String = folder.exportName(deviceName())

    suspend fun exportText(includeSecrets: Boolean): String =
        BackupCodec.encode(service.snapshot(includeSecrets))

    suspend fun exportToFolder(includeSecrets: Boolean): File {
        val text = exportText(includeSecrets)
        return withContext(io) { folder.write(folder.exportName(deviceName()), text) }
    }

    fun preview(text: String): DecodeResult = BackupCodec.decode(text)

    suspend fun listBackups(): List<BackupEntry> = withContext(io) { folder.list() }

    suspend fun previewFile(name: String): DecodeResult = preview(withContext(io) { folder.read(name) })

    suspend fun importFile(name: String): ImportResult = importText(withContext(io) { folder.read(name) })

    suspend fun importText(text: String): ImportResult =
        when (val decoded = preview(text)) {
            is DecodeResult.TooNew -> ImportResult.TooNew(decoded.version)
            is DecodeResult.Invalid -> ImportResult.Invalid(decoded.reason)
            is DecodeResult.Ok -> {
                val undo = BackupCodec.encode(service.snapshot(includeSecrets = true))
                val undoName = withContext(io) { folder.beforeImportName().also { folder.write(it, undo) } }
                service.apply(decoded.backup)
                ImportResult.Applied(undoName)
            }
        }
}
