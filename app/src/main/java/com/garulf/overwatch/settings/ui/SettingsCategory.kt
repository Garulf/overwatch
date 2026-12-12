package com.garulf.overwatch.settings.ui

enum class SettingsCategory(val label: String, val gated: Boolean = false) {
    PROFILES("Profiles"),
    HOME_ROWS("Home rows", gated = true),
    INTEGRATIONS("Integrations", gated = true),
    DISPLAY("Display"),
    APPEARANCE("Appearance"),
    NOTIFICATIONS("Notifications"),
    BACKUP("Backup", gated = true),
    DEVICE("Device", gated = true),
    ABOUT("About"),
}
