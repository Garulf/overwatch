package com.garulf.overwatch.web.registry

import android.util.Log
import com.garulf.overwatch.backup.CopyResult
import com.garulf.overwatch.backup.DecodeResult
import com.garulf.overwatch.backup.ImportResult
import com.garulf.overwatch.backup.REVIEW_BACKUP
import com.garulf.overwatch.backup.RestoreCategory
import com.garulf.overwatch.backup.RestoreRequest
import com.garulf.overwatch.backup.RestoreSelection
import com.garulf.overwatch.backup.SELECTIVE_NOTE
import com.garulf.overwatch.backup.SELECT_CATEGORIES
import com.garulf.overwatch.backup.share.FoundTv
import com.garulf.overwatch.backup.summarize
import com.garulf.overwatch.settings.ui.BAD_COPY_CODE
import com.garulf.overwatch.settings.ui.COPY_LOCKED
import com.garulf.overwatch.settings.ui.COPY_TOO_LARGE
import com.garulf.overwatch.settings.ui.COPY_UNREACHABLE
import com.garulf.overwatch.settings.ui.FIND_TV_WINDOW_MS
import com.garulf.overwatch.settings.ui.INVALID_MESSAGE
import com.garulf.overwatch.settings.ui.SettingsCategory
import com.garulf.overwatch.settings.ui.TOO_NEW_MESSAGE
import com.garulf.overwatch.settings.ui.WRONG_COPY_CODE
import com.garulf.overwatch.settings.ui.importResultMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

private typealias BackupBody = suspend (EntryContext, JsonObject) -> ActionResult

private val COPY_CODE_FORMAT = Regex("\\d{6}")
private const val EXPORT_FAILED = "Couldn't save the backup"
private const val READ_FAILED = "Couldn't read that file"
private const val IMPORT_FAILED = "Couldn't import that file"
private const val DOWNLOAD_FIRST = "Download a backup first."
private const val TV_GONE = "That TV is no longer listed. Search again."

private suspend fun <T> attempt(failure: String, block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("BackupEntries", failure, e)
        Result.failure(IllegalStateException(failure))
    }

internal fun previewJson(decoded: DecodeResult): JsonObject = when (decoded) {
    is DecodeResult.Ok -> {
        val summary = summarize(decoded.backup)
        buildJsonObject {
            put("ok", true)
            val options = decoded.options
            put("previewId", decoded.previewId)
            put("fullUnavailable", options.fullUnavailable)
            put("fullDetail", options.fullDetail)
            put("selectiveNote", SELECTIVE_NOTE)
            put("full", options.initial == RestoreSelection.Full)
            putJsonArray("categories") {
                options.categories.forEach { option ->
                    add(buildJsonObject {
                        put("id", option.category.name)
                        put("label", option.category.label)
                        put("detail", option.detail)
                        put("unavailable", option.unavailable)
                        put("selected", options.initial is RestoreSelection.Only && option.category in options.initial)
                    })
                }
            }
            put("device", summary.device)
            put("exportedAt", summary.exportedAt)
            put("profileCount", summary.profileCount)
            put("pinnedCount", summary.pinnedCount)
            put("hiddenCount", summary.hiddenCount)
            put("location", summary.location)
            put("includesSecrets", summary.includesSecrets)
            put("plexServer", summary.plexServer)
            put("gameHost", summary.gameHost)
            put("steamIdCount", summary.steamIdCount)
            put("youtubeChannelCount", summary.youtubeChannelCount)
            putJsonArray("people") { summary.people.forEach { add(JsonPrimitive(it)) } }
        }
    }
    is DecodeResult.TooNew -> buildJsonObject { put("ok", false); put("message", TOO_NEW_MESSAGE) }
    is DecodeResult.Invalid -> buildJsonObject { put("ok", false); put("message", INVALID_MESSAGE) }
}

private fun JsonObject.selection(initial: RestoreSelection): RestoreSelection? {
    if (isEmpty()) return initial
    if (keys - "previewId" == setOf("full") && flag("full") == true) return RestoreSelection.Full
    if (keys - "previewId" != setOf("categories")) return null
    val raw = this["categories"] as? JsonArray ?: return null
    val categories = mutableSetOf<RestoreCategory>()
    for (id in raw) {
        val category = RestoreCategory.entries.firstOrNull { it.name == id.asText() } ?: return null
        if (!categories.add(category)) return null
    }
    return RestoreSelection.Only(categories)
}

internal suspend fun restorePreview(
    decoded: DecodeResult.Ok,
    args: JsonObject,
    restore: suspend (RestoreRequest) -> ImportResult,
): ImportResult {
    val selection = args.selection(decoded.options.initial) ?: return ImportResult.Invalid(SELECT_CATEGORIES, selectionError = true)
    if (args.isNotEmpty() && args.text("previewId") != decoded.previewId) {
        return ImportResult.Invalid(REVIEW_BACKUP, selectionError = true)
    }
    decoded.options.refusal(selection)?.let { return ImportResult.Invalid(it, selectionError = true) }
    return restore(RestoreRequest(decoded, selection))
}

private fun refusalMessage(decoded: DecodeResult): String =
    if (decoded is DecodeResult.TooNew) TOO_NEW_MESSAGE else INVALID_MESSAGE

private fun importOutcome(result: ImportResult): ActionResult {
    val message = importResultMessage(result)
    return if (result is ImportResult.Applied) {
        ActionResult.Ok(buildJsonObject { put("message", message) })
    } else {
        ActionResult.Invalid(message)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun backupFilesEntry(): SettingEntry {
    val refresh = MutableStateFlow(0)
    val knownFile: suspend (EntryContext, JsonObject) -> String? = { ctx, args ->
        val name = args.text("name")
        name?.takeIf { wanted -> ctx.actions.backup.list().any { it.name == wanted } }
    }
    val export: BackupBody = { ctx, args ->
        attempt(EXPORT_FAILED) { ctx.actions.backup.export(args.flag("secrets") ?: false) }.fold(
            onSuccess = { name ->
                refresh.update { it + 1 }
                ActionResult.Ok(buildJsonObject { put("name", name) })
            },
            onFailure = { ActionResult.Invalid(it.message ?: EXPORT_FAILED) },
        )
    }
    val preview: BackupBody = { ctx, args ->
        attempt(READ_FAILED) { knownFile(ctx, args)?.let { ctx.actions.backup.preview(it) } }.fold(
            onSuccess = { decoded -> if (decoded == null) ActionResult.Stale else ActionResult.Ok(previewJson(decoded)) },
            onFailure = { ActionResult.Invalid(it.message ?: READ_FAILED) },
        )
    }
    val import: BackupBody = { ctx, args ->
        attempt(IMPORT_FAILED) {
            val name = knownFile(ctx, args) ?: return@attempt ActionResult.Stale
            val decoded = ctx.actions.backup.preview(name)
            if (decoded !is DecodeResult.Ok) return@attempt ActionResult.Invalid(refusalMessage(decoded))
            val result = restorePreview(decoded, JsonObject(args - "name"), ctx.actions.backup.import)
            if (result is ImportResult.Applied) refresh.update { it + 1 }
            importOutcome(result)
        }.getOrElse { ActionResult.Invalid(it.message ?: IMPORT_FAILED) }
    }
    return SettingEntry(
        id = "backup.files",
        category = SettingsCategory.BACKUP,
        label = "Backup files",
        gate = Gate.AREA,
        scope = Scope.DEVICE,
        kind = Kind.ListOf(listOf("export", "preview", "import")),
        covers = setOf(
            "backup.folderPath", "backup.export", "backup.list", "backup.preview", "backup.import",
        ),
        read = { ctx ->
            refresh.flatMapLatest {
                flow<JsonElement> {
                    val files = try {
                        ctx.actions.backup.list()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("BackupEntries", "Listing backups failed", e)
                        emptyList()
                    }
                    emit(
                        buildJsonObject {
                            put("folder", ctx.actions.backup.folderPath)
                            put(
                                "files",
                                buildJsonArray {
                                    files.forEach {
                                        add(buildJsonObject { put("name", it.name); put("modifiedAt", it.modifiedAt); put("size", it.size) })
                                    }
                                },
                            )
                        },
                    )
                }
            }
        },
        actions = mapOf("export" to export, "preview" to preview, "import" to import),
    )
}

private data class CopyState(
    val tvs: List<FoundTv> = emptyList(),
    val searching: Boolean = false,
    val decoded: DecodeResult? = null,
)

private class CopySessions {
    private val byClient = ConcurrentHashMap<String, MutableStateFlow<CopyState>>()

    fun of(ctx: EntryContext): MutableStateFlow<CopyState> = byClient.getOrPut(ctx.client) { MutableStateFlow(CopyState()) }
}

private fun copyFromTvEntry(findWindowMs: Long): SettingEntry {
    val sessions = CopySessions()
    val find: BackupBody = { ctx, _ ->
        val session = sessions.of(ctx)
        session.value = CopyState(searching = true)
        withTimeoutOrNull(findWindowMs) {
            ctx.actions.backup.copy.findTvs().collect { found -> session.update { it.copy(tvs = found) } }
        }
        session.update { it.copy(searching = false) }
        ActionResult.Ok()
    }
    val download: BackupBody = { ctx, args ->
        val session = sessions.of(ctx)
        val tv = session.value.tvs.firstOrNull { it.serviceName == args.text("tvId") }
        val code = args.text("code").orEmpty()
        val copy = ctx.actions.backup.copy
        when {
            tv == null -> ActionResult.Invalid(TV_GONE)
            !COPY_CODE_FORMAT.matches(code) -> ActionResult.Invalid(BAD_COPY_CODE)
            else -> when (val result = copy.download(tv, code)) {
                is CopyResult.Ok -> {
                    val decoded = copy.preview(result.text)
                    session.update { it.copy(decoded = decoded) }
                    ActionResult.Ok(previewJson(decoded))
                }
                CopyResult.WrongCode -> ActionResult.Invalid(WRONG_COPY_CODE)
                CopyResult.Locked -> ActionResult.Invalid(COPY_LOCKED)
                CopyResult.TooLarge -> ActionResult.Invalid(COPY_TOO_LARGE)
                CopyResult.Unreachable -> ActionResult.Invalid(COPY_UNREACHABLE)
            }
        }
    }
    val import: BackupBody = { ctx, args ->
        val session = sessions.of(ctx)
        val decoded = session.value.decoded
        if (decoded == null) {
            ActionResult.Invalid(DOWNLOAD_FIRST)
        } else if (decoded !is DecodeResult.Ok) {
            ActionResult.Invalid(refusalMessage(decoded))
        } else {
            attempt(IMPORT_FAILED) {
                restorePreview(decoded, args) { request ->
                    val state = session.value
                    if (state.decoded !== decoded || !session.compareAndSet(state, state.copy(decoded = null))) {
                        ImportResult.Invalid(REVIEW_BACKUP, selectionError = true)
                    } else {
                        ctx.actions.backup.copy.import(request)
                    }
                }
            }.fold(
                onSuccess = ::importOutcome,
                onFailure = { ActionResult.Invalid(it.message ?: IMPORT_FAILED) },
            )
        }
    }
    return SettingEntry(
        id = "backup.copyFromTv",
        category = SettingsCategory.BACKUP,
        label = "Copy from another TV",
        subtitle = "Open Share over network on the other TV first.",
        gate = Gate.AREA,
        scope = Scope.DEVICE,
        kind = Kind.Flow,
        covers = setOf(
            "backup.copy.findTvs", "backup.copy.download", "backup.copy.preview", "backup.copy.import",
        ),
        read = { ctx ->
            sessions.of(ctx).map { state ->
                buildJsonObject {
                    put("searching", state.searching)
                    put(
                        "tvs",
                        buildJsonArray {
                            state.tvs.forEach { add(buildJsonObject { put("id", it.serviceName); put("name", it.name) }) }
                        },
                    )
                    put("preview", state.decoded?.let(::previewJson) ?: JsonNull)
                }
            }.json { it }
        },
        actions = mapOf("find" to find, "download" to download, "import" to import),
    )
}

fun backupEntries(findWindowMs: Long = FIND_TV_WINDOW_MS): List<SettingEntry> =
    listOf(backupFilesEntry(), copyFromTvEntry(findWindowMs))
