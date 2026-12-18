package com.garulf.overwatch.settings.ui

import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.isOwner

fun settingsHeader(active: Profile, ownerHasPin: Boolean, allowed: Boolean = false): String = when {
    active.id.isOwner -> "${active.name} \u00B7 owner, all settings unlocked"
    ownerHasPin && allowed -> "${active.name} \u00B7 can change locked settings"
    ownerHasPin -> "${active.name} \u00B7 some settings need the owner's PIN"
    else -> active.name
}

fun profileRowSubtitle(profile: Profile): String {
    val pin = if (profile.hasPin) "PIN on" else "No PIN"
    return if (profile.id.isOwner) "Owner \u00B7 $pin" else pin
}

fun plexUserValue(profile: Profile): String {
    val link = profile.plexUser ?: return "Not linked"
    return if (link.admin) "Account owner" else link.title
}
