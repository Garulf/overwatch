package com.garulf.overwatch.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.garulf.overwatch.home.canReadRemoteBattery
import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.status.LocalStatusRuntime
import com.garulf.overwatch.update.UpdateState
import com.garulf.overwatch.update.ui.UpdateActions
import com.garulf.overwatch.update.ui.updateStatusText
import com.garulf.overwatch.web.PhoneAccessStatus

@Composable
internal fun setupChecks(
    settings: LauncherSettings,
    actions: SettingsActions,
    unlocked: (SettingsCategory) -> Boolean,
): List<SetupCheck> {
    val checks = mutableListOf<SetupCheck>()
    fun locked(setting: Setting) = SetupCheck(
        setting.category.label, "Ask the owner to review these settings.", setting, Readiness.LOCKED, "Unlock",
    )
    if (unlocked(SettingsCategory.INTEGRATIONS)) {
        checks += integrationChecks(settings, actions)
    } else {
        checks += locked(Setting.PLEX)
    }
    if (unlocked(SettingsCategory.NOTIFICATIONS)) {
        val allowed by actions.notifications.access.collectAsStateWithLifecycle()
        checks += permissionCheck(
            "Notification access", "Show notifications from other apps", Setting.NOTIFICATION_ACCESS, allowed,
            needed = NoticeFamily.SYSTEM in settings.noticeFamilies,
        )
    } else {
        checks += locked(Setting.NOTIFICATION_ACCESS)
    }
    if (unlocked(SettingsCategory.DISPLAY)) {
        checks += displayChecks(settings)
    } else {
        checks += locked(Setting.STATUS)
    }
    if (unlocked(SettingsCategory.DEVICE)) {
        checks += deviceChecks(actions)
    } else {
        checks += locked(Setting.HOME)
    }
    if (actions.updates.mainUser) checks += updateChecks(actions.updates, unlocked(SettingsCategory.SYSTEM))
    return checks
}

@Composable
private fun displayChecks(settings: LauncherSettings): List<SetupCheck> {
    val runtime = LocalStatusRuntime.current ?: return emptyList()
    if (!settings.statusBar.enabled) {
        if (LocalMainUserLock.current) return emptyList()
        return listOf(SetupCheck("Status bar", "Show status over other apps.", Setting.STATUS, Readiness.OPTIONAL))
    }
    val overlay by runtime.overlayGranted.collectAsStateWithLifecycle()
    val usage by runtime.usageGranted.collectAsStateWithLifecycle()
    val error by runtime.error.collectAsStateWithLifecycle()
    val checks = mutableListOf(
        permissionCheck("Display over other apps", "Show the status bar", Setting.OVERLAY, overlay),
        permissionCheck("Usage access", "Detect games and excluded apps", Setting.USAGE, usage),
    )
    if (error != null) checks += SetupCheck("Status bar", "Unable to start the overlay.", Setting.STATUS, Readiness.ACTION)
    return checks
}

@Composable
private fun deviceChecks(actions: SettingsActions): List<SetupCheck> {
    val connected by actions.homeKeyConnected.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var nearby by remember { mutableStateOf(context.canReadRemoteBattery()) }
    LifecycleResumeEffect(context) {
        nearby = context.canReadRemoteBattery()
        onPauseOrDispose {}
    }
    val checks = mutableListOf(
        permissionCheck("Accessibility", "Hold Home and use remote buttons in other apps", Setting.HOME, connected),
        permissionCheck("Nearby devices", "Remote battery levels", Setting.BLUETOOTH, nearby),
    )
    val phone = LocalPhoneAccess.current
    if (phone != null) {
        val enabled by phone.pairings.enabled.collectAsStateWithLifecycle(false)
        val status by phone.status.collectAsStateWithLifecycle()
        if (enabled) {
            val current = status
            checks += when (current) {
                is PhoneAccessStatus.Running -> SetupCheck("Phone access", "Running on this TV", Setting.PHONE)
                PhoneAccessStatus.Starting -> SetupCheck("Phone access", current.message, Setting.PHONE, Readiness.PENDING)
                else -> SetupCheck("Phone access", current.message, Setting.PHONE, Readiness.ACTION)
            }
        }
    }
    val app = LocalPairedTvs.current
    if (app != null && !app.managedUsers.secondary) {
        val lan by app.pairedTvs.lan.state.collectAsStateWithLifecycle()
        if (lan.peers.isNotEmpty()) {
            checks += SetupCheck(
                "Paired TVs", "${lan.connected.size} of ${lan.peers.size} connected", Setting.TVS,
                if (lan.connected.size == lan.peers.size) Readiness.READY else Readiness.ACTION,
            )
        }
    }
    return checks
}

@Composable
private fun updateChecks(updates: UpdateActions, unlocked: Boolean): List<SetupCheck> {
    val current by updates.state.collectAsStateWithLifecycle()
    val allowed by updates.installAccess.collectAsStateWithLifecycle()
    val state = when (current) {
        is UpdateState.Failed -> Readiness.ACTION
        UpdateState.Checking -> Readiness.PENDING
        else -> Readiness.READY
    }
    val checks = mutableListOf(
        SetupCheck(
            "Software updates", updateStatusText(current), Setting.UPDATES, state, "Review",
            lastSuccess = (current as? UpdateState.UpToDate)?.lastChecked,
        ),
    )
    if (unlocked) {
        val prefs by updates.prefs.collectAsStateWithLifecycle()
        if (!allowed && prefs.autoInstall) {
            checks += permissionCheck("Install apps", "Install updates automatically", Setting.INSTALL_ACCESS, granted = false)
        }
    }
    return checks
}
