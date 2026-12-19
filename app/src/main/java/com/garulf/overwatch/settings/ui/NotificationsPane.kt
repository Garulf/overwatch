package com.garulf.overwatch.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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

internal val familyRows = listOf(
    NoticeFamily.SYSTEM to "Other apps",
    NoticeFamily.APPS to "App installs and updates",
    NoticeFamily.GAME_HOST to "Game PC status",
    NoticeFamily.BACKUP to "Backups",
    NoticeFamily.UPDATES to "Overwatch updates",
)

@Composable
internal fun NotificationsPane(settings: LauncherSettings, actions: NotificationActions) {
    val access by actions.access.collectAsStateWithLifecycle()
    SettingRow(title = "Notification access", value = if (access) "On" else "Off", onClick = actions.openAccess)
    MainUserRow("Show toasts") {
        SettingRow(
            title = "Show toasts",
            trailing = { focused -> SettingsToggle(settings.showToasts, focused) },
            onClick = { actions.setShowToasts(!settings.showToasts) },
        )
    }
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
}
