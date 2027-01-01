package com.garulf.overwatch.sync.data

import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.decodeLockedAreas
import kotlinx.serialization.json.Json

/** A review is local to one agreement. Never retain a packet or show credentials in the review. */
internal data class SyncConflict(
    val group: String,
    val key: String,
    val revision: String,
    val label: String,
    val here: String,
    val there: String,
    val weakensLock: Boolean,
    val needsSignIn: Boolean,
    val retryOnly: Boolean,
    val nameTaken: Boolean = false,
) {
    override fun toString() = label
}

internal data class SyncChoice(val conflict: SyncConflict, val keepHere: Boolean)

internal fun conflict(
    group: String,
    name: String?,
    key: String,
    local: Field,
    remote: Field,
    needsSignIn: Boolean = false,
): SyncConflict {
    val title = fieldTitle(key)
    return SyncConflict(
        group, key, digest(Json.encodeToString(listOf(local, remote))),
        if (name == null) title else "$name · $title",
        describe(key, local.value), describe(key, remote.value),
        weakensLock(key, local.value, remote.value), needsSignIn, needsSignIn && local.value == null,
    )
}

internal fun weakensLock(key: String, here: String?, there: String?) = when (key) {
    PIN -> here != null && there == null
    LOCKED_AREAS -> !decodeLockedAreas(there).containsAll(decodeLockedAreas(here))
    CAN_CHANGE_SETTINGS, CAN_VIEW_CAMERAS, CAN_WATCH_LIVE -> here == "false" && there == "true"
    else -> false
}

private fun fieldTitle(key: String) = when (key) {
    PIN -> "PIN"
    PLEX -> "Plex server"
    PLEX_USER -> "Plex Home sign-in"
    YOUTUBE -> "YouTube sign-in"
    STEAM -> "Steam key"
    GRID -> "SteamGridDB key"
    NAME -> "Name"
    ACCENT -> "Accent color"
    AVATAR -> "Avatar"
    STEAM_ID -> "Steam library"
    CHANNELS -> "YouTube channels"
    ORDER -> "Pinned app order"
    HOST -> "Gaming PC"
    LOCATION -> "Weather location"
    UNIT -> "Temperature unit"
    SOUNDS -> "Interface sounds"
    NAVIGATION -> "Navigation sounds"
    TOASTS -> "Notifications"
    ALLOW_REMOTE_OVERRIDES -> "Personal remote buttons"
    BUILT_IN_PLEX_PLAYER -> "Built-in Plex player"
    LIVE_TV -> "Live TV"
    LIVE_FREE -> "Free live channels"
    LIVE_TUNER -> "Live TV tuner"
    LIVE_CHANGE_ON_REST -> "Changing channels without OK"
    RECENT_PORTRAITS -> "Recent portraits"
    UPDATE_AUTO_INSTALL -> "Automatic updates"
    APPS_ORDER -> "App order"
    PICKER_RULE -> "Profile picker"
    REMOTE_BUTTONS, REMOTE_OVERRIDES -> "Remote buttons"
    STATUS_BAR -> "Status bar"
    STREAMING -> "Game streaming"
    LOCKED_AREAS -> "Locked settings"
    CAN_CHANGE_SETTINGS -> "Settings access"
    CAN_VIEW_CAMERAS -> "Camera access"
    CAN_WATCH_LIVE -> "Live TV access"
    UPDATE_INTERVAL -> "Update interval"
    else -> when {
        key.startsWith(NOTICE) -> "Notices · ${key.removePrefix(NOTICE).lowercase().replace('_', ' ')}"
        key.startsWith(APP) -> "App · ${key.removePrefix(APP)}"
        key.startsWith(DEFAULT) -> "Playback · ${key.substringAfterLast('/')}"
        else -> "Settings"
    }
}

private fun describe(key: String, value: String?): String = when {
    key == PIN -> if (value == null) "No PIN" else "PIN set"
    isGrant(key) -> if (value == null) "Signed out" else "Connected"
    key == LOCKED_AREAS -> decodeLockedAreas(value).joinToString { it.label }.ifEmpty { "None" }
    key == CAN_CHANGE_SETTINGS || key == CAN_VIEW_CAMERAS || key == CAN_WATCH_LIVE -> if (value == "true") "Allowed" else "Restricted"
    value == null -> "Not set"
    key == NAME || key == HOST -> value
    key == LOCATION -> Json.decodeFromString<GeoLocation>(value).name
    key == STATUS_BAR -> decodeStatusBar(value).run { if (enabled) "On · $opacity%" else "Off" }
    key == STREAMING -> decodeStreaming(value).run { "${client.label} · ${options.resolution.label}" }
    key == STEAM_ID -> "Ending in ${value.takeLast(4)}"
    value == "true" -> "On"
    value == "false" -> "Off"
    key == UNIT || key == AVATAR || key == ACCENT || key == PICKER_RULE || key == APPS_ORDER || key.startsWith(DEFAULT) ->
        value.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
    key == UPDATE_INTERVAL -> "$value min"
    key == CHANNELS || key == ORDER -> "${Json.decodeFromString<List<String>>(value).size} items"
    else -> "Custom"
}
