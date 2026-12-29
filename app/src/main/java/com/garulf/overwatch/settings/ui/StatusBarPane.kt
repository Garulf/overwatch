package com.garulf.overwatch.settings.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.garulf.overwatch.backup.share.lanIpv4
import com.garulf.overwatch.home.NetworkKind
import com.garulf.overwatch.home.RemoteStatus
import com.garulf.overwatch.status.Indicator
import com.garulf.overwatch.status.IndicatorOptions
import com.garulf.overwatch.status.LocalStatusRuntime
import com.garulf.overwatch.status.STATUS_PORT
import com.garulf.overwatch.status.StatusRuntime
import com.garulf.overwatch.status.StatusSettings
import com.garulf.overwatch.status.StatusStrip
import com.garulf.overwatch.status.SystemReadings
import com.garulf.overwatch.status.Visibility
import com.garulf.overwatch.status.VisibleItems

@Composable
internal fun StatusBarPane(actions: SettingsActions) {
    val runtime = LocalStatusRuntime.current ?: return
    val config by runtime.settings.collectAsStateWithLifecycle()
    val overlay by runtime.overlayGranted.collectAsStateWithLifecycle()
    val usage by runtime.usageGranted.collectAsStateWithLifecycle()
    val error by runtime.error.collectAsStateWithLifecycle()
    val access by actions.notifications.access.collectAsStateWithLifecycle()
    val items by runtime.indicators.collectAsStateWithLifecycle()
    val profile by runtime.profile.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Column(Modifier.padding(horizontal = paneSidePadding())) {
        SectionHeader("Status bar")
        MainUserRow("Show over other apps") {
            ToggleRow("Show over other apps", "Hide temporarily from Quick Access.", config.enabled) { enabled ->
                runtime.edit { it.copy(enabled = enabled) }
            }
        }
        if (!config.enabled) return@Column
        error?.let { InfoRow(it) }
        SettingRow("Display over other apps", value = if (overlay) "Allowed" else "Required") {
            actions.launchSettings(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
        }
        SettingRow("Usage access", "Detect games and excluded apps.", if (usage) "Allowed" else "Off") {
            actions.launchSettings(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        SettingRow("Notification access", "Detect playback, including muted videos.", if (access) "Allowed" else "Off") {
            actions.notifications.openAccess()
        }
        if (!usage && config.excluded.isNotEmpty()) {
            InfoRow("Overlay paused", "Allow usage access to identify excluded apps.")
        }
        SectionHeader("Background opacity · ${config.opacity}%")
        val sample = items.ifEmpty { listOf(Indicator("preview", "Back door", "lock-open", 0xffffcf68.toInt(), "")) }
        Column(Modifier.background(Brush.horizontalGradient(listOf(Color(0xff152738), Color(0xff986346), Color(0xff427699))))) {
            StatusStrip(
                config, sample, VisibleItems.everything(sample),
                SystemReadings(
                    NetworkKind.WIFI,
                    unread = 3,
                    remote = RemoteStatus(connected = true, batteryPercent = 80),
                    profile = profile,
                    updatePending = true,
                ),
            )
        }
    }
    if (!config.enabled) return
    if (LocalMainUserLock.current) {
        Column(Modifier.padding(horizontal = paneSidePadding())) { InfoRow("Status bar options", SET_ON_MAIN_USER) }
        return
    }
    ScaleSlider(
        "Background opacity", "TRANSPARENT", "OPAQUE", remember { (0..100).toList() }, config.opacity,
        onChange = { value -> runtime.edit { it.copy(opacity = value) } },
        reset = 36,
    )
    Column(Modifier.padding(horizontal = paneSidePadding())) {
        ValueRow("Show changes for", StatusSettings.durations, config.seconds, { "$it seconds" }, { value ->
            runtime.edit { it.copy(seconds = value) }
        })
        SectionHeader("Overwatch")
        for (item in config.systemItems) {
            ValueRow(item.label, Visibility.entries, config.visibility[item] ?: Visibility.AUTO, { it.label }, { mode ->
                runtime.edit { it.copy(visibility = it.visibility + (item to mode)) }
            })
        }
        OrderRows("Overwatch order", config.systemItems, { it.label }) { order ->
            runtime.edit { it.copy(systemOrder = order) }
        }
        SectionHeader("Home Assistant")
        if (items.isEmpty()) InfoRow("No active indicators", "Set up the receiver under Integrations.")
        val ordered = config.ordered(items)
        for (source in ordered) {
            key(source.id) { IndicatorSettings(source, config, runtime) }
        }
        if (ordered.size > 1) OrderRows("Indicator order", ordered, { it.title }) { order ->
            runtime.edit { it.copy(indicatorOrder = order.map(Indicator::id)) }
        }
        Exclusions(runtime, config)
    }
}

@Composable
private fun IndicatorSettings(source: Indicator, config: StatusSettings, runtime: StatusRuntime) {
    val options = config.overrides[source.id]
    val item = source.configured(options)
    fun edit(change: (IndicatorOptions) -> IndicatorOptions) = runtime.edit {
        val value = change(it.overrides[source.id] ?: IndicatorOptions())
        it.copy(overrides = it.overrides + (source.id to value))
    }
    var open by remember { mutableStateOf(false) }
    SettingRow(item.title, item.state.take(100), if (open) "Collapse" else "Options") { open = !open }
    if (open) {
        ToggleRow("Hide during media and games", on = item.hideOnMedia) { on -> edit { it.copy(hideOnMedia = on) } }
        ToggleRow("Show changes", on = item.showChanges) { on -> edit { it.copy(showChanges = on) } }
        ToggleRow("Show title", on = item.showTitle) { on -> edit { it.copy(showTitle = on) } }
        SettingRow("Use Home Assistant defaults") {
            runtime.edit { it.copy(overrides = it.overrides - source.id) }
        }
    }
}

@Composable
private fun <T> OrderRows(title: String, items: List<T>, label: (T) -> String, change: (List<T>) -> Unit) {
    var open by remember { mutableStateOf(false) }
    SettingRow(title, value = if (open) "Done" else "Edit") { open = !open }
    if (open) items.forEachIndexed { index, item ->
        ValueRow(label(item), items.indices.toList(), index, { "Position ${it + 1}" }, { target ->
            val result = items.toMutableList()
            result.add(target, result.removeAt(index))
            change(result)
        })
    }
}

@Composable
private fun Exclusions(runtime: StatusRuntime, config: StatusSettings) {
    var open by remember { mutableStateOf(false) }
    SettingRow("Hide in apps", "Hide everything, including changes and always-visible items.", "${config.excluded.size} selected") {
        open = !open
    }
    if (!open) return
    val apps by runtime.apps.apps.collectAsStateWithLifecycle()
    val labels = apps.orEmpty().associate { it.packageName to it.label }
    for (pkg in labels.keys + config.excluded) {
        ToggleRow(labels[pkg] ?: pkg, on = pkg in config.excluded) { hidden ->
            runtime.edit { it.copy(excluded = if (hidden) it.excluded + pkg else it.excluded - pkg) }
        }
    }
}

@Composable
internal fun StatusIntegration() {
    val runtime = LocalStatusRuntime.current ?: return
    val config by runtime.settings.collectAsStateWithLifecycle()
    val enabled by runtime.receiverEnabled.collectAsStateWithLifecycle()
    val error by runtime.receiverError.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var reveal by remember { mutableStateOf(false) }
    ToggleRow("Receive status indicators", "Accept Perch status updates on this network. Use only on a trusted LAN.", enabled) {
        runtime.enableReceiver(it)
    }
    if (enabled) {
        if (!config.enabled) InfoRow("Turn on Show over other apps in Display to start the receiver.")
        error?.let { InfoRow(it) }
        SettingRow("Connection details", "Target only status indicators here. Keep toasts and cameras on Perch.") { reveal = true }
        if (reveal) {
            SettingsDialog("Home Assistant", onDismiss = { reveal = false }, buttons = { focus ->
                DialogButton("Close", { reveal = false }, Modifier.focusRequester(focus))
            }) {
                DialogText(
                    "Add this TV in the Perch integration.",
                    "Host   ${lanIpv4(context) ?: "No network"}",
                    "Port   $STATUS_PORT",
                    "Token   ${runtime.receiverToken()}",
                )
            }
        }
    }
}
