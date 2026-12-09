package com.garulf.overwatch.backup

import com.garulf.overwatch.settings.displayLabel

data class BackupSummary(
    val device: String,
    val exportedAt: String,
    val profileCount: Int,
    val pinnedCount: Int,
    val hiddenCount: Int,
    val location: String?,
    val includesSecrets: Boolean,
)

fun summarize(b: BackupFile): BackupSummary {
    val apps = b.profiles.flatMap { it.apps }
    return BackupSummary(
        device = b.device,
        exportedAt = b.exportedAt,
        profileCount = b.profiles.size,
        pinnedCount = apps.count { it.pinned },
        hiddenCount = apps.count { it.hidden },
        location = b.launcher.location?.displayLabel(),
        includesSecrets = b.secrets != null,
    )
}
