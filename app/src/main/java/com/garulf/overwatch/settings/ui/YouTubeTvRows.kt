package com.garulf.overwatch.settings.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.garulf.overwatch.youtube.READ_TV_LISTINGS
import com.garulf.overwatch.youtube.canReadTvListings
import com.garulf.overwatch.youtube.history.HistoryState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf

data class YouTubeTvActions(
    val recommendations: Flow<Boolean>,
    val setRecommendations: (Boolean) -> Unit,
    val history: StateFlow<HistoryState>,
    val setHistory: (Boolean) -> Unit,
    val setLookupEnabled: (Boolean) -> Unit,
    val clearHistory: () -> Unit,
    val notificationAccess: StateFlow<Boolean>,
    val openNotificationAccess: () -> Unit,
    val openSettings: (Intent) -> Unit,
    val watchNext: Flow<Boolean> = flowOf(false),
    val setWatchNext: (Boolean) -> Unit = {},
)

@Composable
internal fun YouTubeTvRows(actions: YouTubeTvActions) {
    val history by actions.history.collectAsStateWithLifecycle()
    val access by actions.notificationAccess.collectAsStateWithLifecycle()
    var clearing by remember { mutableStateOf(false) }
    var disabling by remember { mutableStateOf(false) }
    TvListingsToggle(
        title = "YouTube recommendations",
        subtitle = "Show recommendations and subscription videos shared by YouTube. Profiles using the same Android user see the same videos.",
        enabled = actions.recommendations,
        setEnabled = actions.setRecommendations,
        openSettings = actions.openSettings,
    )
    ToggleRow(
        title = "YouTube history",
        subtitle = "Save progress for videos watched in YouTube. Paired TVs share recent titles and progress with this profile.",
        on = history.enabled,
    ) { enabled ->
        if (!enabled && history.entries.isNotEmpty()) disabling = true else actions.setHistory(enabled)
    }
    if (history.enabled && !access) {
        SettingRow(
            title = "Allow notification access",
            subtitle = "Overwatch needs access to check what's playing in YouTube.",
            onClick = actions.openNotificationAccess,
        )
    }
    if (history.enabled) {
        TvListingsToggle(
            title = "YouTube app progress",
            subtitle = "Show unfinished videos from Android TV’s Watch Next in History and Continue Watching. Other profiles using this Android user may see the same progress.",
            enabled = actions.watchNext,
            setEnabled = actions.setWatchNext,
            openSettings = actions.openSettings,
        )
        ToggleRow(
            title = "YouTube video lookup",
            subtitle = "If Overwatch can't match a video locally, send its title and channel to YouTube. Requires signing in to YouTube in Overwatch.",
            on = history.lookupEnabled,
            onToggle = actions.setLookupEnabled,
        )
        SettingRow(
            title = "Clear YouTube history",
            subtitle = "Remove this profile's saved videos and progress from Overwatch on this TV.",
            onClick = { clearing = true },
        )
    }
    if (clearing || disabling) {
        ConfirmDialog(
            title = if (disabling) "Turn off history and clear progress?" else "Clear YouTube history?",
            prompt = "Overwatch will clear saved progress here, withdraw this TV's recent videos from paired TVs and turn off YouTube app progress. Your YouTube account history stays the same.",
            confirmLabel = if (disabling) "Turn off and clear" else "Clear",
            onConfirm = {
                if (disabling) actions.setHistory(false) else actions.clearHistory()
                clearing = false
                disabling = false
            },
            onCancel = {
                clearing = false
                disabling = false
            },
        )
    }
}

@Composable
private fun TvListingsToggle(
    title: String,
    subtitle: String,
    enabled: Flow<Boolean>,
    setEnabled: (Boolean) -> Unit,
    openSettings: (Intent) -> Unit,
) {
    val context = LocalContext.current
    val selected by enabled.collectAsStateWithLifecycle(false)
    var allowed by remember { mutableStateOf(context.canReadTvListings()) }
    var denied by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = granted
        denied = !granted
        if (granted) setEnabled(true)
    }
    LifecycleResumeEffect(context) {
        allowed = context.canReadTvListings()
        onPauseOrDispose {}
    }
    ToggleRow(title = title, subtitle = subtitle, on = selected) { enable ->
        if (!enable || allowed) {
            setEnabled(enable)
        } else {
            permission.launch(READ_TV_LISTINGS)
        }
    }
    if (!allowed && (selected || denied)) {
        SettingRow(
            title = "TV listings permission",
            subtitle = "Open Android app permissions to allow TV listings for Overwatch.",
            onClick = {
                openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            },
        )
    }
}
