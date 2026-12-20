package com.garulf.overwatch.settings.ui

import com.garulf.overwatch.notify.NoticeTarget
import com.garulf.overwatch.settings.SettingsArea

enum class SettingsCategory(val label: String, val area: SettingsArea? = null) {
    SEARCH("Search settings"),
    PROFILES("Profiles"),
    SETUP("Setup checklist"),
    HEALTH("Integration health"),
    HOME_ROWS("Home rows", SettingsArea.HOME_ROWS),
    INTEGRATIONS("Integrations", SettingsArea.INTEGRATIONS),
    DISPLAY("Display", SettingsArea.DISPLAY),
    APPEARANCE("Appearance", SettingsArea.APPEARANCE),
    NOTIFICATIONS("Notifications", SettingsArea.NOTIFICATIONS),
    BACKUP("Backup", SettingsArea.BACKUP),
    DEVICE("Device", SettingsArea.DEVICE),
    SYSTEM("System", SettingsArea.SYSTEM),
    ABOUT("About"),
}

fun settingsCategoryFor(target: NoticeTarget): SettingsCategory? = when (target) {
    NoticeTarget.Backup -> SettingsCategory.BACKUP
    NoticeTarget.SoftwareUpdates -> SettingsCategory.SYSTEM
    is NoticeTarget.SystemIntent, is NoticeTarget.OpenApp, NoticeTarget.Games, NoticeTarget.Doorbell -> null
}
