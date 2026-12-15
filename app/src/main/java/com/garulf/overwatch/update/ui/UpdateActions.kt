package com.garulf.overwatch.update.ui

import com.garulf.overwatch.update.UpdateChannel
import com.garulf.overwatch.update.UpdateInterval
import com.garulf.overwatch.update.UpdatePrefs
import com.garulf.overwatch.update.UpdateState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

internal const val UPDATE_INTERVAL_HINT = "Automatic updates use this interval too."

data class UpdateActions(
    val state: StateFlow<UpdateState>,
    val prefs: StateFlow<UpdatePrefs>,
    val installAccess: StateFlow<Boolean>,
    val checkNow: () -> Unit,
    val apply: () -> Unit,
    val applyFromPhone: () -> Unit,
    val restartNow: () -> Unit,
    val setChannel: (UpdateChannel) -> Unit,
    val setInterval: (UpdateInterval) -> Unit,
    val setAutoInstall: (Boolean) -> Unit,
    val setAutoRestart: (Boolean) -> Unit,
    val autoRestart: StateFlow<Boolean>,
    val dismissError: () -> Unit,
    val openInstallAccess: () -> Unit,
    val mainUser: Boolean,
) {
    companion object {
        val Unavailable = UpdateActions(
            state = MutableStateFlow(UpdateState.UpToDate(null)),
            prefs = MutableStateFlow(UpdatePrefs()),
            installAccess = MutableStateFlow(false),
            checkNow = {},
            apply = {},
            applyFromPhone = {},
            restartNow = {},
            setChannel = {},
            setInterval = {},
            setAutoInstall = {},
            setAutoRestart = {},
            autoRestart = MutableStateFlow(true),
            dismissError = {},
            openInstallAccess = {},
            mainUser = false,
        )
    }
}

fun updateStatusText(state: UpdateState): String = when (state) {
    is UpdateState.UpToDate -> "Up to date"
    UpdateState.Checking -> "Checking"
    is UpdateState.Available -> "Update available: ${state.release.version.name}"
    is UpdateState.Downloading -> "Downloading ${state.release.version.name} (${percent(state.bytes, state.total)}%)"
    is UpdateState.Ready -> "Ready to install ${state.release.version.name}"
    is UpdateState.Installing -> "Installing ${state.release.version.name}"
    is UpdateState.RestartRequired -> "Restart required for ${state.release.version.name}"
    is UpdateState.Failed -> "Update error"
}

private fun percent(bytes: Long, total: Long): Int =
    if (total <= 0) 0 else (bytes * 100 / total).toInt().coerceIn(0, 100)
