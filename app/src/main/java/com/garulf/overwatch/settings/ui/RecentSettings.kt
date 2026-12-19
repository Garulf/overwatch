package com.garulf.overwatch.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.launch

@Composable
internal fun RecentSettings(profile: ProfileId) {
    val store = LocalPairedTvs.current?.recentStore ?: return
    val scope = rememberCoroutineScope()
    val preferences by remember(profile) { store.observe(profile) }.collectAsStateWithLifecycle(null)
    val current = preferences ?: return
    SectionHeader("Recent")
    ToggleRow(
        title = "Resume Plex with one press",
        subtitle = "Open unfinished movies and episodes in your player. Turn off to see details first.",
        on = current.resumePlex,
    ) { enabled -> scope.launch { store.setResume(profile, enabled) } }
    if (current.dismissed.isNotEmpty()) {
        SettingRow("Restore removed items", "Show items that still qualify for Recent again.") {
            scope.launch { store.restore(profile) }
        }
    }
}
