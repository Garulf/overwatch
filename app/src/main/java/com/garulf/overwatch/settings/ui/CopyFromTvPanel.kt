package com.garulf.overwatch.settings.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.garulf.overwatch.backup.CopyResult
import com.garulf.overwatch.backup.DecodeResult
import com.garulf.overwatch.backup.ImportResult
import com.garulf.overwatch.backup.RestoreRequest
import com.garulf.overwatch.backup.share.FoundTv
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

const val LOOKING_FOR_TVS = "Looking for TVs..."
const val NO_TVS_FOUND = "No other TVs found. Open Share over network on the other TV and try again."
const val BAD_COPY_CODE = "The code is 6 digits."
const val WRONG_COPY_CODE = "Wrong code."
const val COPY_LOCKED = "Too many wrong codes. Close the share screen on that TV and open it again."
const val COPY_UNREACHABLE = "Couldn't reach that TV."
const val COPY_TOO_LARGE = "That backup is too large."
const val FIND_TV_WINDOW_MS = 10_000L

private val CODE_FORMAT = Regex("\\d{6}")

data class CopyFromTvActions(
    val findTvs: () -> Flow<List<FoundTv>>,
    val download: suspend (FoundTv, String) -> CopyResult,
    val preview: suspend (String) -> DecodeResult,
    val import: suspend (RestoreRequest) -> ImportResult,
    val showMessage: (String) -> Unit,
) {
    companion object {
        val Unavailable = CopyFromTvActions(
            findTvs = { kotlinx.coroutines.flow.emptyFlow() },
            download = { _, _ -> CopyResult.Unreachable },
            preview = { DecodeResult.Invalid("unavailable") },
            import = { ImportResult.Invalid("unavailable") },
            showMessage = {},
        )
    }
}

private sealed interface CopyStep {
    data object Choosing : CopyStep
    data class EnteringCode(val tv: FoundTv, val error: String? = null) : CopyStep
    data class Confirming(val decoded: DecodeResult) : CopyStep
    data object Importing : CopyStep
}

@Composable
internal fun CopyFromTvPanel(actions: CopyFromTvActions, onClose: () -> Unit, searchMs: Long = FIND_TV_WINDOW_MS) {
    var step by remember { mutableStateOf<CopyStep>(CopyStep.Choosing) }
    var tvs by remember { mutableStateOf<List<FoundTv>>(emptyList()) }
    var searching by remember { mutableStateOf(true) }
    var searchRound by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var download by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(searchRound) {
        searching = true
        tvs = emptyList()
        withTimeoutOrNull(searchMs) { actions.findTvs().collect { tvs = it } }
        searching = false
    }

    fun submit(tv: FoundTv, text: String) {
        if (busy) return
        if (!CODE_FORMAT.matches(text)) {
            step = CopyStep.EnteringCode(tv, BAD_COPY_CODE)
            return
        }
        busy = true
        download = scope.launch {
            try {
                step = nextStep(actions, tv, text)
            } finally {
                busy = false
            }
        }
    }

    when (val current = step) {
        CopyStep.Choosing -> {
            BackHandler(onBack = onClose)
            when {
                tvs.isNotEmpty() -> tvs.forEach { tv -> SettingRow(title = tv.name, onClick = { step = CopyStep.EnteringCode(tv) }) }
                searching -> InfoRow(LOOKING_FOR_TVS)
                else -> {
                    InfoRow(NO_TVS_FOUND)
                    SettingRow(title = "Try again", onClick = { searchRound++ })
                }
            }
        }
        is CopyStep.EnteringCode -> TextEntryPanel(
            title = "Code shown on ${current.tv.name}",
            initial = "",
            hint = null,
            error = current.error,
            onSubmit = { text -> submit(current.tv, text) },
            onClose = {
                download?.cancel()
                step = CopyStep.Choosing
            },
        )
        is CopyStep.Confirming -> ImportConfirmDialog(
            preview = current.decoded,
            onImport = { request ->
                step = CopyStep.Importing
                scope.launch {
                    actions.showMessage(importMessage(actions, request))
                    onClose()
                }
            },
            onCancel = { step = CopyStep.Choosing },
        )
        CopyStep.Importing -> Unit
    }
}

private suspend fun nextStep(actions: CopyFromTvActions, tv: FoundTv, code: String): CopyStep =
    when (val result = actions.download(tv, code)) {
        is CopyResult.Ok -> CopyStep.Confirming(actions.preview(result.text))
        CopyResult.WrongCode -> CopyStep.EnteringCode(tv, WRONG_COPY_CODE)
        CopyResult.Locked -> CopyStep.EnteringCode(tv, COPY_LOCKED)
        CopyResult.TooLarge -> CopyStep.EnteringCode(tv, COPY_TOO_LARGE)
        CopyResult.Unreachable -> CopyStep.EnteringCode(tv, COPY_UNREACHABLE)
    }

private suspend fun importMessage(actions: CopyFromTvActions, request: RestoreRequest): String =
    try {
        importResultMessage(actions.import(request))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        "Couldn't import that file"
    }
