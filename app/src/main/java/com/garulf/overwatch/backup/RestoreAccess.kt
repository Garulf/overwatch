package com.garulf.overwatch.backup

import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.SettingsAccess
import com.garulf.overwatch.settings.SettingsArea
import com.garulf.overwatch.settings.settingsAccess

internal data class RestoreAccess(
    val settings: SettingsAccess,
    val personalOnly: String?,
    val remoteOwner: Boolean,
) {
    init {
        require(settings.ownerPresent == (personalOnly == null))
    }

    fun refusal(category: RestoreCategory): String? = when (category) {
        RestoreCategory.APPEARANCE -> locked(SettingsArea.APPEARANCE) ?: locked(SettingsArea.DISPLAY)
        RestoreCategory.HOME -> locked(SettingsArea.HOME_ROWS)
        RestoreCategory.INTEGRATIONS -> locked(SettingsArea.INTEGRATIONS)
        RestoreCategory.NOTIFICATIONS -> locked(SettingsArea.NOTIFICATIONS)
        RestoreCategory.REMOTE -> locked(SettingsArea.DEVICE) ?: remoteRefusal()
        RestoreCategory.PROFILES -> if (settings.ownerPresent) null else "Only the owner can import profiles and access settings."
    }

    fun remoteRefusal() = if (remoteOwner) null else "Use the owner profile to restore shared remote buttons."

    fun locked(area: SettingsArea) = if (settings.isLocked(area)) "Ask the owner to unlock ${area.label}." else null
}

internal fun LauncherSettings.tvRestoreAccess(profile: ProfileId, active: ProfileId?, verifiedOwnerHash: String?): RestoreAccess? {
    if (profile != active || profiles.none { it.id == profile }) return null
    val access = settingsAccess(profile, profiles, locks)
    val verified = verifiedOwnerHash != null && profiles.any { it.id.isOwner && it.pinHash == verifiedOwnerHash }
    val authorized = access.copy(ownerPresent = access.ownerPresent || verified)
    return RestoreAccess(authorized, profile.value.takeUnless { authorized.ownerPresent }, remoteOwner = profile.isOwner)
}

internal fun LauncherSettings.phoneRestoreAccess(active: ProfileId?, pinUnlocked: Boolean): RestoreAccess? {
    if (active == null || profiles.none { it.id == active }) return null
    val owner = profiles.firstOrNull { it.id.isOwner } ?: return null
    val access = SettingsAccess(locks, ownerPresent = !owner.hasPin || pinUnlocked, personAllowed = false)
    return RestoreAccess(
        access, active.value.takeUnless { access.ownerPresent },
        remoteOwner = if (owner.hasPin) pinUnlocked else active.isOwner,
    )
}
