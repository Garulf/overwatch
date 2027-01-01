package com.garulf.overwatch.web.registry

import android.content.Intent
import android.util.Log
import com.garulf.overwatch.BuildConfig
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.ui.HiddenApp
import com.garulf.overwatch.status.Indicator
import com.garulf.overwatch.status.StatusRuntime
import com.garulf.overwatch.status.StatusSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

fun buildRegistry(
    hiddenApps: (ProfileId) -> Flow<List<HiddenApp>>,
    unhide: suspend (ProfileId, String) -> Unit,
    isAppInFront: () -> Boolean,
    launch: (Intent) -> Unit,
    version: String = BuildConfig.VERSION_NAME,
    managedSecondary: Boolean = false,
): SettingsRegistry {
    val openOnTv: OpenOnTv = { intent ->
        when {
            !isAppInFront() -> ActionResult.Invalid(OPEN_ON_TV_FIRST)
            launched(launch, intent) -> ActionResult.Ok()
            else -> ActionResult.Invalid(COULD_NOT_OPEN)
        }
    }
    val entries = simpleEntries(version) +
        statusEntries(openOnTv) +
        integrationEntries() +
        profileEntries(hiddenApps, unhide) +
        deviceEntries(openOnTv) +
        backupEntries() +
        updateEntries()
    return SettingsRegistry(if (managedSecondary) entries.filterNot { it.setOnMainUser() } else entries)
}

private fun SettingEntry.setOnMainUser(): Boolean = when {
    id.startsWith("display.") || id.startsWith("weather.") || id.startsWith("stream.") -> true
    id.startsWith("statusBar.") -> kind != Kind.OnTv
    id.startsWith("appearance.") -> scope == Scope.DEVICE
    id.startsWith("notifications.") -> kind != Kind.OnTv
    else -> id in setOf(
        "apps.order", "profiles.pickerRule", "moonlight.host", "moonlight.streamClient", "plex.builtInPlayer",
        "plex.liveTv", "plex.liveFree", "plex.liveTuner", "plex.liveChangeOnRest",
    )
}

private fun launched(launch: (Intent) -> Unit, intent: Intent): Boolean = try {
    launch(intent)
    true
} catch (e: RuntimeException) {
    Log.w("WebRegistry", "Could not open ${intent.action} on the TV", e)
    false
}

class StatusRuntimeControls(private val runtime: StatusRuntime) : StatusControls {
    override val settings: Flow<StatusSettings> = runtime.settings
    override fun edit(transform: (StatusSettings) -> StatusSettings) = runtime.edit(transform)
    override val indicators: Flow<List<Indicator>> = runtime.indicators
    override val overlayGranted: Flow<Boolean> = runtime.overlayGranted
    override val usageGranted: Flow<Boolean> = runtime.usageGranted
    override val receiverEnabled: Flow<Boolean> = runtime.receiverEnabled
    override fun enableReceiver(on: Boolean) = runtime.enableReceiver(on)
    override val doorbellCameraSet: Flow<Boolean> = runtime.camera.map { it.isNotEmpty() }
    override fun setDoorbellCamera(url: String) = runtime.setCamera(url)
    override val launchableApps: Flow<List<Pair<String, String>>> =
        runtime.apps.apps.map { apps -> apps.orEmpty().map { it.packageName to it.label } }
}
