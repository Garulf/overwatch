package com.garulf.overwatch.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import com.garulf.overwatch.ambient.AMBIENT_PREVIEW_TITLE
import com.garulf.overwatch.ambient.ANDROID_SCREENSAVER_TITLE
import com.garulf.overwatch.home.band.BandRowKind
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.settings.ui.SettingsCategory.*

internal enum class Setting(
    val category: SettingsCategory,
    val title: String,
    val keywords: String = "",
    val expand: String? = null,
    val fallback: String? = expand,
) {
    CHECKLIST(SETUP, "Setup checklist", "permissions configuration"),
    CONNECTIONS(HEALTH, "Integration health", "status connections retry reconnect refresh"),
    ME(PROFILES, "My profile", "edit person"),
    PROFILE_NAME(PROFILES, "Name", "rename person", "My profile"),
    BACKGROUND(PROFILES, "Home background", "theme dim gradient accent artwork", "My profile"),
    AVATAR(PROFILES, "Avatar", "picture", "My profile"),
    PIN(PROFILES, "PIN", "password change set", "My profile"),
    PLEX_USER(PROFILES, "Plex user", "home link account", "My profile"),
    ADD_PERSON(PROFILES, "Add a person", "new profile"),
    PICKER(PROFILES, "Show the picker", "switch person wake"),
    LOCKS(PROFILES, "Locked settings", "owner permissions pin", fallback = "Home rows"),
    ACTIVITY(PROFILES, "My activity", "watch time played games used apps dashboard"),
    SPOILERS(HOME_ROWS, "Hide episode spoilers", "plex thumbnails plot summary"),
    SIDEBAR_PREVIEWS(HOME_ROWS, "Sidebar previews", "menu sections startup order"),
    LIVE_ROW(HOME_ROWS, BandRowKind.LIVE.heading, "order move hide live tv channels favorites", fallback = "Sidebar previews"),
    NEW_ROW(HOME_ROWS, BandRowKind.WHATS_NEW.heading, "order move hide uploads new plex content"),
    RECOMMENDED_ROW(HOME_ROWS, BandRowKind.RECOMMENDED.heading, "order move hide content recommendations"),
    SAVED_ROW(HOME_ROWS, BandRowKind.WATCH_LATER.heading, "order move hide saved videos movies shows"),
    APPS_ROW(HOME_ROWS, BandRowKind.APPS.heading, "order move hide unpinned"),
    THEMED_ROWS(HOME_ROWS, THEMED_ROWS_LABEL, "themed rows moods genres hourly plex", fallback = "Sidebar previews"),
    THEMED_COLLECTIONS(HOME_ROWS, THEMED_COLLECTIONS_LABEL, "themed movie hourly", fallback = "Sidebar previews"),
    RESUME_PLEX(HOME_ROWS, "Resume Plex with one press", "recent details first play continue removed items"),
    HIDDEN_APPS(HOME_ROWS, "Hidden apps", "unhide show"),
    LOCATION(INTEGRATIONS, "Location", "weather city forecast"),
    UNIT(INTEGRATIONS, "Temperature unit", "weather fahrenheit celsius"),
    CLEAR_LOCATION(INTEGRATIONS, "Clear location", "weather", fallback = "Location"),
    STEAM(INTEGRATIONS, "Steam", "library games"),
    STEAM_KEY(INTEGRATIONS, "API key", "steam web", "Steam"),
    STEAM_ID(INTEGRATIONS, "SteamID64", "steam id account", "Steam"),
    PLEX(INTEGRATIONS, "Plex", "server sign in movies shows"),
    PLAYER(INTEGRATIONS, PLEX_PLAYER_LABEL, "playback movies channels hallmark holiday commercials"),
    PLEX_RECEIVER(INTEGRATIONS, PLEX_RECEIVER_LABEL, "plex companion cast receiver remote playback", fallback = PLEX_PLAYER_LABEL),
    INTRO(INTEGRATIONS, "Skip intros automatically", "plex playback", fallback = PLEX_PLAYER_LABEL),
    CREDITS(INTEGRATIONS, "Skip credits automatically", "plex playback", fallback = PLEX_PLAYER_LABEL),
    YOUTUBE(INTEGRATIONS, "YouTube", "videos channels"),
    ADD_CHANNEL(INTEGRATIONS, "Add channel", "youtube", "YouTube"),
    PHONE_CHANNELS(INTEGRATIONS, "Add channels from your phone", "youtube", "YouTube"),
    GOOGLE_CLIENT(INTEGRATIONS, "Google Cloud client", "youtube oauth secret", "YouTube"),
    GOOGLE_ACCOUNT(INTEGRATIONS, "Google account", "youtube subscriptions sign in", "YouTube", "Google Cloud client"),
    SYNC(INTEGRATIONS, "Sync now", "youtube google subscriptions", "YouTube", "Google Cloud client"),
    FEEDS(INTEGRATIONS, "Refresh now", "youtube channels", "YouTube"),
    RECOMMENDATIONS(INTEGRATIONS, "YouTube recommendations", "tv listings", "YouTube"),
    HISTORY(INTEGRATIONS, "YouTube history", "watch progress", "YouTube"),
    CLEAR_HISTORY(INTEGRATIONS, "Clear YouTube history", "delete progress", "YouTube", "YouTube history"),
    WATCH_NEXT(INTEGRATIONS, "YouTube app progress", "watch next", "YouTube", "YouTube history"),
    LOOKUP(INTEGRATIONS, "YouTube video lookup", "history", "YouTube", "YouTube history"),
    LISTINGS(INTEGRATIONS, "TV listings permission", "youtube recommendations", "YouTube", "YouTube recommendations"),
    HISTORY_ACCESS(INTEGRATIONS, "Allow notification access", "youtube history", "YouTube", "YouTube history"),
    MOONLIGHT(INTEGRATIONS, "Moonlight", "sunshine moonshine game host"),
    PC(INTEGRATIONS, "Gaming PC", "address host add switch paired computers", "Moonlight"),
    PAIR(INTEGRATIONS, "Pair this TV", "pc host", "Moonlight", "Gaming PC"),
    STREAMING(INTEGRATIONS, "Game streaming", "moonlight sunshine"),
    CLIENT(INTEGRATIONS, STREAM_CLIENT_LABEL, "client moonlight", "Game streaming"),
    RESOLUTION(INTEGRATIONS, "Resolution", "4k", "Game streaming"),
    FPS(INTEGRATIONS, "Frame rate", "fps", "Game streaming"),
    BITRATE(INTEGRATIONS, "Bitrate", expand = "Game streaming"),
    CODEC(INTEGRATIONS, "Video codec", "hevc h264 av1", "Game streaming"),
    HDR(INTEGRATIONS, "HDR", expand = "Game streaming"),
    AUDIO(INTEGRATIONS, "Audio", "surround sound", "Game streaming"),
    PACING(INTEGRATIONS, "Frame pacing", expand = "Game streaming"),
    STATS(INTEGRATIONS, "Show stream stats", expand = "Game streaming"),
    GRID(INTEGRATIONS, "SteamGridDB", "covers art api key"),
    HA(INTEGRATIONS, "Home Assistant", "ha connect devices scenes quick access"),
    FAVORITES(INTEGRATIONS, "Quick Access favorites", "home assistant pins", fallback = "Home Assistant"),
    RECEIVER(INTEGRATIONS, "Receive status indicators", "perch home assistant receiver"),
    MUSIC(INTEGRATIONS, MUSIC_TITLE, "songs albums artists playlists radio library"),
    FRIGATE(INTEGRATIONS, FRIGATE_TITLE, "nvr video security overview stream"),
    INTERFACE(DISPLAY, INTERFACE_STYLE_TITLE, "next big picture theme skin look kodi"),
    COLOR_MODE(DISPLAY, COLOR_MODE_TITLE, "light dark day night sunrise sunset theme next", fallback = INTERFACE_STYLE_TITLE),
    FEATURED_ROW(DISPLAY, FEATURED_ROW_TITLE, "next home hero slideshow pause slides", fallback = INTERFACE_STYLE_TITLE),
    UI_SCALE(DISPLAY, "Automatically Scale User Interface", "ui scale font larger text"),
    IMAGE_SCALE(DISPLAY, "Automatically Scale Image", "screen size overscan"),
    AMBIENT(DISPLAY, AMBIENT_PREVIEW_TITLE, "screensaver scenes gentle motion plex artwork"),
    ANDROID_SCREENSAVER(DISPLAY, ANDROID_SCREENSAVER_TITLE, "ambient idle time"),
    STATUS(DISPLAY, "Show over other apps", "status bar overlay"),
    OVERLAY(DISPLAY, "Display over other apps", "status bar overlay permission", fallback = "Show over other apps"),
    USAGE(DISPLAY, "Usage access", "status bar permission", fallback = "Show over other apps"),
    OPACITY(DISPLAY, "Background opacity", "status bar", fallback = "Show over other apps"),
    DURATION(DISPLAY, "Show changes for", "status bar duration", fallback = "Show over other apps"),
    HIDE(DISPLAY, "Hide in apps", "status bar exclude", fallback = "Show over other apps"),
    EFFECTS(APPEARANCE, "Low effects", "performance animations"),
    RECENT(APPEARANCE, RECENT_PORTRAITS_TITLE, "covers home"),
    SOUNDS(APPEARANCE, "UI sounds", "audio"),
    NAVIGATION(APPEARANCE, "Navigation sounds", "audio", fallback = "UI sounds"),
    ACCENT(APPEARANCE, "Accent color", "theme colour"),
    NOTIFICATION_ACCESS(NOTIFICATIONS, "Notification access", "permission"),
    TOASTS(NOTIFICATIONS, "Show toasts", "popups"),
    OTHER_APPS(NOTIFICATIONS, "Other apps"),
    APP_UPDATES(NOTIFICATIONS, "App installs and updates"),
    GAME_STATUS(NOTIFICATIONS, "Game PC status"),
    BACKUP_NOTICES(NOTIFICATIONS, "Backups"),
    UPDATE_NOTICES(NOTIFICATIONS, "Overwatch updates"),
    DOORBELL(NOTIFICATIONS, "Doorbell notifications", "camera hls live preview home assistant"),
    EXPORT(BACKUP, "Export to file", "save"),
    STORAGE(BACKUP, "Manage storage", "delete cleanup artwork cache space downloads files"),
    IMPORT(BACKUP, "Import from file", "restore selective categories"),
    KEYS(BACKUP, "Include sign-ins and keys", "passwords accounts"),
    SHARE(BACKUP, "Share over network", "phone download upload"),
    COPY(BACKUP, "Copy from another TV", "transfer"),
    WIFI(DEVICE, "Wi-Fi", "network internet"),
    ANDROID_DISPLAY(DEVICE, "Display", "android resolution"),
    SOUND(DEVICE, "Sound", "android audio"),
    REMOTE(DEVICE, "Remote buttons", "rebind remap shortcuts scenes", fallback = "Hold Home for quick settings"),
    HOME(DEVICE, "Hold Home for quick settings", "accessibility remote button double tap switcher"),
    BLUETOOTH(DEVICE, "Bluetooth devices", "nearby permission battery remote"),
    CONTROLLERS(DEVICE, "Controllers", "pair bluetooth input test battery gamepad player use here another tv"),
    PHONE(DEVICE, "Phone access", "pair web browser remote library computer send to tv queue"),
    TVS(DEVICE, "Paired TVs", "sync conflicts resume linked profiles"),
    ANDROID(DEVICE, "All settings", "android system"),
    UPDATES(SYSTEM, "Software Updates", "overwatch version check"),
    INSTALL_ACCESS(SYSTEM, "Install without asking", "permission unknown apps", fallback = "Software Updates"),
    CHANNEL(SYSTEM, "Update Channel", "beta stable"),
    INTERVAL(SYSTEM, "Update check interval", "frequency"),
    AUTO_INSTALL(SYSTEM, "Install updates automatically"),
    VERSION(ABOUT, "Overwatch", "version"),
}

private val shortcuts = listOf(Setting.WIFI, Setting.INTERFACE, Setting.PLEX, Setting.HIDDEN_APPS, Setting.UPDATES)

private val separators = Regex("[^a-z0-9]+")
private val whitespace = Regex("\\s+")
private fun normalized(text: String) = text.lowercase().replace(separators, "")

internal fun findSettings(query: String): List<Setting> {
    val terms = query.trim().split(whitespace).map(::normalized).filter(String::isNotEmpty)
    if (terms.isEmpty()) return emptyList()
    val prefix = terms.joinToString("")
    return Setting.entries.filter { entry ->
        val text = normalized(listOfNotNull(entry.title, entry.category.label, entry.expand, entry.keywords).joinToString(" "))
        terms.all { it in text }
    }.sortedBy {
        val title = normalized(it.title)
        when {
            title == prefix -> 0
            normalized(it.category.label) == prefix -> 1
            title.startsWith(prefix) -> 2
            prefix in title -> 3
            else -> 4
        }
    }
}

@Composable
internal fun SettingsSearch(
    query: String,
    onChange: (String) -> Unit,
    actions: SettingsActions,
    deviceUnlocked: Boolean,
    locked: (Setting) -> Boolean,
    open: (Setting, String) -> Unit,
) {
    val focus = LocalFocusManager.current
    val activityAvailable = actions.profiles.activity != null
    val owner = actions.profiles.active.isOwner
    val results = remember(query, actions.profiles.managedSecondary, actions.updates.mainUser, deviceUnlocked, activityAvailable, owner) {
        val entries = if (query.isBlank()) shortcuts else findSettings(query)
        entries.filter {
            when {
                it == Setting.STORAGE -> owner && actions.updates.mainUser
                it == Setting.ACTIVITY -> activityAvailable
                it == Setting.ANDROID_SCREENSAVER -> deviceUnlocked
                it.category == SYSTEM -> actions.updates.mainUser
                !actions.profiles.managedSecondary -> true
                it.category == PROFILES -> it == Setting.PLEX_USER
                else -> it != Setting.TVS
            }
        }
    }
    EntryField(
        text = query,
        onTextChange = onChange,
        secret = false,
        onDone = { if (results.isNotEmpty()) focus.moveFocus(FocusDirection.Down) },
        modifier = Modifier,
        placeholder = "Find a setting",
    )
    if (query.isBlank()) SectionHeader("Shortcuts")
    if (results.isEmpty()) {
        InfoRow("No matching settings", "Try a shorter name or another keyword.")
    }
    results.forEach { entry ->
        key(entry) {
            SettingRow(
                title = entry.title,
                subtitle = listOfNotNull(entry.category.label, entry.expand).joinToString("  ›  "),
                value = if (locked(entry)) "Owner PIN" else null,
            ) { open(entry, entry.title) }
        }
    }
}
