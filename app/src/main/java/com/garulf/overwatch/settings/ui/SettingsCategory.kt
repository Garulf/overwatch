package com.garulf.overwatch.settings.ui

import com.garulf.overwatch.notify.NoticeTarget

enum class SettingsCategory(val label: String, val gated: Boolean = false) {
    PROFILES("Profiles"),
    HOME_ROWS("Home rows", gated = true),
    INTEGRATIONS("Integrations", gated = true),
    DISPLAY("Display"),
    APPEARANCE("Appearance"),
    NOTIFICATIONS("Notifications"),
    BACKUP("Backup", gated = true),
    DEVICE("Device", gated = true),
    SYSTEM("System"),
    ABOUT("About"),
}

fun settingsCategoryFor(target: NoticeTarget): SettingsCategory? = when (target) {
    NoticeTarget.Backup -> SettingsCategory.BACKUP
    NoticeTarget.SoftwareUpdates -> SettingsCategory.SYSTEM
    is NoticeTarget.SystemIntent, is NoticeTarget.OpenApp, NoticeTarget.Games -> null
}
