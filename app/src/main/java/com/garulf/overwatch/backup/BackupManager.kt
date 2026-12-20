package com.garulf.overwatch.backup

import com.garulf.overwatch.notify.NoticePoster
import com.garulf.overwatch.notify.importAppliedEvent
import com.garulf.overwatch.notify.importInvalidEvent
import com.garulf.overwatch.notify.importTooNewEvent
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.SettingsArea
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.encodeUtf8

sealed interface ImportResult {
    data class Applied(val undoFile: String) : ImportResult
    data class TooNew(val version: Int) : ImportResult
    data class Invalid(val reason: String, val selectionError: Boolean = false) : ImportResult
}

class BackupManager(
    private val service: BackupService,
    private val folder: BackupFolder,
    private val deviceName: () -> String,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val codec: CoroutineDispatcher = Dispatchers.Default,
    private val notices: NoticePoster = NoticePoster.None,
    private val profileImportAllowed: () -> Boolean = { true },
    private val mainUserLock: () -> Boolean = { false },
) {
    private val imports = Mutex()

    val folderPath: String get() = folder.dir.path

    fun exportFileName(): String = folder.exportName(deviceName())

    suspend fun exportText(includeSecrets: Boolean): String =
        encode(service.snapshot(includeSecrets))

    suspend fun exportToFolder(includeSecrets: Boolean): File {
        val text = exportText(includeSecrets)
        return withContext(io) { folder.write(folder.exportName(deviceName()), text) }
    }

    private suspend fun encode(backup: BackupFile): String = withContext(codec) { BackupCodec.encode(backup) }

    internal suspend fun removeBackup(entry: BackupEntry): Boolean = imports.withLock {
        withContext(io) { folder.remove(entry) }
    }

    suspend fun listBackups(): List<BackupEntry> = withContext(io) { folder.list() }

    internal inner class Imports(private val access: (LauncherSettings) -> RestoreAccess?) {
        private suspend fun currentOptions(backup: BackupFile, allowed: Boolean = profileImportAllowed()): RestoreOptions? {
            val current = service.settingsForRestore() ?: return null
            return backup.restoreOptions(
                profileImportAllowed = allowed,
                remoteAvailable = service.remoteAvailable,
                localIds = current.profiles.mapTo(mutableSetOf()) { it.id.value },
                access = access(current) ?: return null,
                mainUserLock = mainUserLock(),
            )
        }

        suspend fun channelImportRefusal(): String? {
            val current = service.settingsForRestore()?.let(access) ?: return REVIEW_BACKUP
            return current.locked(SettingsArea.BACKUP) ?: current.locked(SettingsArea.INTEGRATIONS)
        }

        suspend fun preview(text: String): DecodeResult = withContext(codec) {
            val decoded = BackupCodec.decode(text)
            if (decoded !is DecodeResult.Ok) return@withContext decoded
            val options = currentOptions(decoded.backup) ?: return@withContext DecodeResult.Invalid(REVIEW_BACKUP)
            val id = (text + options).encodeUtf8().sha256().hex()
            decoded.copy(options = options, previewId = id)
        }

        suspend fun previewFile(name: String): DecodeResult = preview(withContext(io) { folder.read(name) })

        suspend fun importFile(name: String, selection: RestoreSelection? = null): ImportResult =
            importDecoded(previewFile(name), selection)

        suspend fun importText(text: String, selection: RestoreSelection? = null): ImportResult =
            importDecoded(preview(text), selection)

        suspend fun restore(request: RestoreRequest): ImportResult = importDecoded(request.preview, request.selection)

        suspend fun importDecoded(
            decoded: DecodeResult,
            selection: RestoreSelection? = null,
        ): ImportResult = imports.withLock {
            when (decoded) {
                is DecodeResult.TooNew -> ImportResult.TooNew(decoded.version)
                is DecodeResult.Invalid -> ImportResult.Invalid(decoded.reason)
                is DecodeResult.Ok -> applyDecoded(decoded, selection ?: decoded.options.initial)
            }.also { notices.post(it.toEvent()) }
        }

        private suspend fun applyDecoded(decoded: DecodeResult.Ok, selection: RestoreSelection): ImportResult {
            val backup = decoded.backup
            val allowed = profileImportAllowed()
            val options = currentOptions(backup, allowed) ?: return ImportResult.Invalid(REVIEW_BACKUP, selectionError = true)
            options.refusal(selection)?.let { return ImportResult.Invalid(it, selectionError = true) }
            if (decoded.previewId.isNullOrBlank() || decoded.options != options) {
                return ImportResult.Invalid(REVIEW_BACKUP, selectionError = true)
            }
            val undo = service.snapshot(includeSecrets = selection == RestoreSelection.Full && backup.secrets != null)
                .copy(undoCategories = (selection as? RestoreSelection.Only)?.categories)
            val text = encode(undo)
            val undoName = withContext(io) { folder.beforeImportName().also { folder.write(it, text) } }
            if (currentOptions(backup) != options) return ImportResult.Invalid(REVIEW_BACKUP, selectionError = true)
            withContext(NonCancellable) { service.apply(backup, selection, allowed, options.personalOnly) }
            return ImportResult.Applied(undoName)
        }
    }
}

private fun ImportResult.toEvent() = when (this) {
    is ImportResult.Applied -> importAppliedEvent()
    is ImportResult.TooNew -> importTooNewEvent()
    is ImportResult.Invalid -> importInvalidEvent()
}
