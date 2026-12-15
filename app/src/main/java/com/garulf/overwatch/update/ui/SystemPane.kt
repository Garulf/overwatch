package com.garulf.overwatch.update.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.garulf.overwatch.BuildConfig
import com.garulf.overwatch.settings.ui.InfoRow
import com.garulf.overwatch.settings.ui.SectionHeader
import com.garulf.overwatch.settings.ui.SettingRow
import com.garulf.overwatch.settings.ui.ToggleRow
import com.garulf.overwatch.settings.ui.ValueRow
import com.garulf.overwatch.update.UpdateChannel
import com.garulf.overwatch.update.UpdateInterval
import com.garulf.overwatch.update.UpdatePrefs
import com.garulf.overwatch.update.UpdateState

@Composable
internal fun SystemPane(
    updates: UpdateActions,
    unlocked: Boolean,
    ownerGate: @Composable () -> Unit,
    clock: () -> Long = System::currentTimeMillis,
) {
    SectionHeader("Updates", first = true)
    if (!updates.mainUser) {
        InfoRow("Installed version", value = BuildConfig.VERSION_NAME)
        InfoRow("Updates are managed from the owner's profile")
        return
    }
    val state by updates.state.collectAsState()
    val prefs by updates.prefs.collectAsState()
    val installAccess by updates.installAccess.collectAsState()

    SoftwareUpdatesRow(state, updates, clock)
    UpdateDetails(state, updates)
    if (!installAccess) InstallAccessRow(updates.openInstallAccess)
    if (unlocked) OwnerRows(prefs, updates) else ownerGate()
}

@Composable
private fun UpdateDetails(state: UpdateState, updates: UpdateActions) {
    when (state) {
        is UpdateState.Available -> PatchNotesCard(state.release)
        is UpdateState.Downloading, is UpdateState.Installing -> AutoRestartRow(updates)
        else -> Unit
    }
}

@Composable
private fun AutoRestartRow(updates: UpdateActions) {
    val on by updates.autoRestart.collectAsState()
    ToggleRow(title = "Automatically restart when complete", on = on, onToggle = updates.setAutoRestart)
}

@Composable
private fun InstallAccessRow(open: () -> Unit) {
    SettingRow(
        title = "Install without asking",
        subtitle = "Updates will ask before installing. Allow Overwatch to install apps so they don't have to.",
        value = "Off",
        onClick = open,
    )
}

@Composable
private fun OwnerRows(prefs: UpdatePrefs, updates: UpdateActions) {
    ValueRow(
        title = "Update Channel",
        options = UpdateChannel.entries,
        current = prefs.channel,
        label = UpdateChannel::label,
        description = UpdateChannel::description,
        onPick = updates.setChannel,
    )
    if (prefs.channel == UpdateChannel.BETA) {
        SettingRow(
            title = "Return to Stable Channel",
            subtitle = "This will revert the currently selected beta channel to the Stable Channel.",
            trailing = { focused -> RowButton("Leave Beta", focused) },
            onClick = { updates.setChannel(UpdateChannel.STABLE) },
        )
    }
    ValueRow(
        title = "Update check interval",
        subtitle = UPDATE_INTERVAL_HINT,
        options = UpdateInterval.entries,
        current = prefs.interval,
        label = UpdateInterval::label,
        onPick = updates.setInterval,
    )
    ToggleRow(title = "Install updates automatically", on = prefs.autoInstall, onToggle = updates.setAutoInstall)
}

private val UpdateChannel.label: String
    get() = when (this) {
        UpdateChannel.STABLE -> "Stable"
        UpdateChannel.BETA -> "Beta"
    }

private val UpdateChannel.description: String
    get() = when (this) {
        UpdateChannel.STABLE -> "Recommended experience for most users."
        UpdateChannel.BETA -> "Testing for new features. Updates frequently."
    }
