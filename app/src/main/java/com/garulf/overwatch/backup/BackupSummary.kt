package com.garulf.overwatch.backup

import com.garulf.overwatch.youtube.sanitizeChannels
import com.garulf.overwatch.gamestream.displayName
import com.garulf.overwatch.settings.displayLabel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class BackupSummary(
    val device: String,
    val exportedAt: String,
    val profileCount: Int,
    val pinnedCount: Int,
    val hiddenCount: Int,
    val location: String?,
    val includesSecrets: Boolean,
    val plexServer: String?,
    val playDefaultCount: Int,
    val gameHost: String?,
    val steamIdCount: Int,
    val youtubeChannelCount: Int,
    val people: List<String>,
)

fun summarize(b: BackupFile): BackupSummary {
    val people = if (b.schemaVersion >= 5) importedProfiles(b.profiles) else emptyList()
    val sections = if (b.schemaVersion >= 5) {
        val imported = people.map { it.id.value }.toSet()
        b.profiles.filter { it.id in imported }.distinctBy { it.id }
    } else {
        b.profiles
    }
    val apps = sections.flatMap { it.apps }
    return BackupSummary(
        device = b.device,
        exportedAt = b.exportedAt,
        profileCount = if (b.schemaVersion >= 5) people.size else sections.size,
        pinnedCount = apps.count { it.pinned },
        hiddenCount = apps.count { it.hidden },
        location = b.launcher.location?.displayLabel(),
        includesSecrets = b.secrets != null,
        plexServer = b.integrations.plex?.name,
        playDefaultCount = sections.sumOf { it.playDefaults.size },
        gameHost = b.integrations.gameHost?.displayName(),
        steamIdCount = sections.count { it.steamId != null },
        youtubeChannelCount = sections.sumOf { sanitizeChannels(it.youtubeChannels).size },
        people = people.map { it.name },
    )
}

fun formatSavedAt(iso: String, zone: ZoneId, is24Hour: Boolean, locale: Locale): String {
    val instant = runCatching { Instant.parse(iso) }.getOrNull() ?: return iso
    val pattern = if (is24Hour) "MMM d, HH:mm" else "MMM d, h:mm a"
    return DateTimeFormatter.ofPattern(pattern, locale).withZone(zone).format(instant)
}
