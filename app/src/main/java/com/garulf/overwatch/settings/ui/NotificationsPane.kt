package com.garulf.overwatch.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.garulf.overwatch.status.LocalStatusRuntime
import com.garulf.overwatch.status.validCamera
import com.garulf.overwatch.profile.isOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.ui.SettingsToggle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class NotificationActions(
    val access: StateFlow<Boolean>,
    val openAccess: () -> Unit,
    val setShowToasts: (Boolean) -> Unit,
    val setFamily: (NoticeFamily, Boolean) -> Unit,
) {
    companion object {
        val Unavailable = NotificationActions(MutableStateFlow(false), {}, {}, { _, _ -> })
    }
}

internal const val DOORBELL_TITLE = "Doorbell camera"
internal const val DOORBELL_ADDRESS_ERROR = "Use an HTTP or HTTPS address without a username or password."

internal val familyRows = listOf(
    NoticeFamily.SYSTEM to "Other apps",
    NoticeFamily.APPS to "App installs and updates",
    NoticeFamily.GAME_HOST to "Game PC status",
    NoticeFamily.BACKUP to "Backups",
    NoticeFamily.UPDATES to "Overwatch updates",
    NoticeFamily.DOORBELL to "Doorbell notifications",
)

@Composable
internal fun NotificationsPane(settings: LauncherSettings, actions: NotificationActions) {
    val access by actions.access.collectAsStateWithLifecycle()
    SectionHeader("Delivery", first = true)
    SettingRow(title = "Notification access", value = if (access) "On" else "Off", onClick = actions.openAccess)
    MainUserRow("Show toasts") {
        SettingRow(
            title = "Show toasts",
            trailing = { focused -> SettingsToggle(settings.showToasts, focused) },
            onClick = { actions.setShowToasts(!settings.showToasts) },
        )
    }
    SectionHeader("Notification types")
    familyRows.forEach { (family, title) ->
        val on = family in settings.noticeFamilies
        MainUserRow(title) {
            SettingRow(
                title = title,
                trailing = { focused -> SettingsToggle(on, focused) },
                onClick = { actions.setFamily(family, !on) },
            )
        }
    }
    if (!LocalMainUserLock.current) DoorbellSettings()
}

@Composable
private fun DoorbellSettings() {
    val runtime = LocalStatusRuntime.current ?: return
    val person by runtime.profile.collectAsStateWithLifecycle()
    if (person?.id?.isOwner != true) return
    val url by runtime.camera.collectAsStateWithLifecycle()
    val enabled by runtime.receiverEnabled.collectAsStateWithLifecycle()
    val overlay by runtime.overlayGranted.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    SectionHeader("Doorbell preview")
    SettingRow(DOORBELL_TITLE, if (url.isEmpty()) "Set a live HLS feed" else "Show a muted preview for 15 seconds") {
        editing = !editing
    }
    if (editing) {
        TextEntryPanel(
            title = "Camera stream", initial = "", secret = true,
            hint = "Enter an HTTP or HTTPS HLS address. Leave blank to remove.", error = error,
            onSubmit = { value ->
                if (validCamera(value.trim())) {
                    runtime.setCamera(value.trim())
                    error = null
                    editing = false
                } else error = DOORBELL_ADDRESS_ERROR
            },
            onClose = { editing = false },
        )
    }
    if (url.isNotEmpty()) {
        if (!enabled || !overlay) InfoRow("Enable the status bar, overlay permission and Home Assistant receiver.")
        else SettingRow("Preview doorbell", "Requires doorbell notifications") { runtime.doorbell.tryEmit(false) }
    }
}
