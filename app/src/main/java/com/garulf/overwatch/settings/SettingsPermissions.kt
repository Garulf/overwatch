package com.garulf.overwatch.settings

import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner

enum class SettingsArea(val label: String, val detail: String) {
    HOME_ROWS("Home rows", "Row order, visibility, content and hidden apps"),
    INTEGRATIONS("Integrations", "Weather, Steam, Plex, YouTube, Moonlight and Home Assistant"),
    DISPLAY("Display", "UI scale, screen size, screensaver and the status bar"),
    APPEARANCE("Appearance", "Low effects, Recent art and sounds. Accent color stays open"),
    NOTIFICATIONS("Notifications", "Toasts and which notices show"),
    BACKUP("Backup", "Export, import and copy from another TV"),
    DEVICE("Device", "Android settings, remote buttons, phone access and paired TVs"),
    SYSTEM("Software updates", "When Overwatch checks for and installs updates"),
}

val DEFAULT_LOCKED_AREAS: Set<SettingsArea> = setOf(
    SettingsArea.HOME_ROWS,
    SettingsArea.INTEGRATIONS,
    SettingsArea.BACKUP,
    SettingsArea.DEVICE,
    SettingsArea.SYSTEM,
)

data class SettingsLocks(
    val locked: Set<SettingsArea> = DEFAULT_LOCKED_AREAS,
    val allowed: Set<ProfileId> = emptySet(),
    val cameraViewers: Set<ProfileId> = emptySet(),
    val liveViewers: Set<ProfileId> = emptySet(),
) {
    fun isAllowed(person: ProfileId): Boolean = person.isOwner || person in allowed
}

data class SettingsAccess(
    val locks: SettingsLocks,
    val ownerPresent: Boolean,
    val personAllowed: Boolean,
) {
    fun canChange(area: SettingsArea): Boolean = ownerPresent || personAllowed || area !in locks.locked

    fun isLocked(area: SettingsArea): Boolean = !canChange(area)

    companion object {
        val Open = SettingsAccess(SettingsLocks(), ownerPresent = true, personAllowed = true)
    }
}

fun settingsAccess(active: ProfileId?, profiles: List<Profile>, locks: SettingsLocks): SettingsAccess {
    val ownerHasPin = profiles.firstOrNull { it.id.isOwner }?.hasPin != false
    val ownerPresent = !ownerHasPin || active?.isOwner == true
    return SettingsAccess(locks, ownerPresent, personAllowed = active != null && locks.isAllowed(active))
}

fun encodeLockedAreas(areas: Set<SettingsArea>): String = areas.map { it.name }.sorted().joinToString(",")

fun decodeLockedAreas(text: String?): Set<SettingsArea> {
    if (text == null) return DEFAULT_LOCKED_AREAS
    val names = text.split(',').map { it.trim() }.toSet()
    return SettingsArea.entries.filterTo(mutableSetOf()) { it.name in names }
}
