package com.garulf.overwatch.ambient

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.garulf.overwatch.OverwatchApp
import com.garulf.overwatch.quick.SettingsIntents
import com.garulf.overwatch.settings.ui.InfoRow
import com.garulf.overwatch.settings.ui.SectionHeader
import com.garulf.overwatch.settings.ui.SettingRow
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.settings.ui.ToggleRow
import com.garulf.overwatch.settings.ui.ValueRow
import com.garulf.overwatch.ui.LauncherDialog
import com.garulf.overwatch.ui.LocalProfilePickerOpen
import com.garulf.overwatch.ui.modal.RegisterModal
import com.garulf.overwatch.ui.requestFocusIfAttached
import java.io.IOException
import kotlinx.coroutines.launch

internal const val AMBIENT_PREVIEW_TITLE = "Preview Overwatch Ambient"
internal const val ANDROID_SCREENSAVER_TITLE = "Android screensaver settings"

@Composable
internal fun AmbientRows(actions: SettingsActions, lowEffects: Boolean, deviceUnlocked: Boolean) {
    val profile = actions.profiles.active
    var preview by remember(profile) { mutableStateOf(false) }
    var message by remember(profile) { mutableStateOf<String?>(null) }

    SectionHeader("Screensaver")
    SettingRow(AMBIENT_PREVIEW_TITLE, "Press any direction or Back to return. Locked profiles show only the clock.") {
        message = null
        preview = true
    }
    message?.let { InfoRow(it) }
    if (deviceUnlocked) {
        SettingRow(ANDROID_SCREENSAVER_TITLE, "Select Overwatch Ambient and set the idle time on supported TVs.") {
            actions.launchSettings(SettingsIntents.screensaver())
        }
    }

    val app = LocalContext.current.applicationContext as? OverwatchApp ?: return
    if (preview) {
        if (LocalProfilePickerOpen.current) {
            LaunchedEffect(Unit) { preview = false }
        } else {
            AmbientPreview(onDismiss = { preview = false }) {
                AmbientHost(app.container) {
                    preview = false
                    message = "Stop playback to preview the screensaver."
                }
            }
        }
    }

    val preferences = remember(profile) { AmbientPreferences(profile) }
    val options by remember(preferences) { preferences.observe(app) }.collectAsStateWithLifecycle(null)
    val current = options ?: return

    fun update(change: (AmbientOptions) -> AmbientOptions) {
        app.container.appScope.launch {
            message = try {
                preferences.edit(app, change)
                null
            } catch (_: IOException) {
                "Couldn’t save screensaver options."
            }
        }
    }

    ToggleRow("Plex artwork", "Movies and shows recently added to this profile’s library.", current.plex) { on ->
        update { it.copy(plex = on) }
    }
    ToggleRow("Weather", "Use the location and units from Integrations.", current.weather) { on ->
        update { it.copy(weather = on) }
    }
    ToggleRow("Home Assistant", "Show the status of favorite devices. Scenes stay hidden.", current.home) { on ->
        update { it.copy(home = on) }
    }
    ValueRow("Change scene every", AmbientOptions.intervals, current.seconds, { "$it seconds" }, { seconds ->
        update { it.copy(seconds = seconds) }
    })
    ToggleRow(
        "Gentle motion", if (lowEffects) "Disabled by Low effects." else "Slow zoom and crossfade between pictures.",
        current.animate(lowEffects), enabled = !lowEffects,
    ) { on -> update { it.copy(motion = on) } }
}

@Composable
internal fun AmbientPreview(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    RegisterModal()
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { onDismiss() }
    LauncherDialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocusIfAttached() }
        Box(
            Modifier.fillMaxSize()
                .focusRequester(focus)
                .onPreviewKeyEvent {
                    if (it.type == KeyEventType.KeyUp) onDismiss()
                    true
                }
                .focusable()
                .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        ) {
            content()
        }
    }
}
