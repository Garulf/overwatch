package com.garulf.overwatch.quick

import android.content.Context
import android.graphics.PixelFormat
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.garulf.overwatch.AppContainer
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.settings.SettingsLocks
import com.garulf.overwatch.settings.settingsAccess
import com.garulf.overwatch.shell.QuickTab
import com.garulf.overwatch.status.FullStatusStrip
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.accent
import com.garulf.overwatch.ui.LauncherDisplay
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.lightMode
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.sound.LocalUiSounds
import com.garulf.overwatch.ui.sound.uiSoundKeys
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.ui.theme.color
import kotlinx.coroutines.flow.map

private const val OVERLAY_SCRIM_ALPHA = 0.5f
private val NEXT_PANEL_DROP = 16.dp

/** A focusable window over whatever app is in front; the app keeps running underneath. Single use: open once, then close. */
internal class QuickOverlayWindow(context: Context) : SavedStateRegistryOwner, ViewModelStoreOwner {
    override val lifecycle = LifecycleRegistry(this)
    override val viewModelStore = ViewModelStore()
    private val savedState = SavedStateRegistryController.create(this)
    override val savedStateRegistry get() = savedState.savedStateRegistry
    private val manager = context.getSystemService(WindowManager::class.java)
    private val view = ComposeView(context)

    fun open(content: @Composable () -> Unit) {
        savedState.performRestore(null)
        lifecycle.currentState = Lifecycle.State.RESUMED
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
        view.setViewTreeViewModelStoreOwner(this)
        view.setContent(content)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        manager.addView(view, params)
    }

    fun close() {
        view.disposeComposition()
        if (view.parent != null) manager.removeViewImmediate(view)
        lifecycle.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}

@Composable
internal fun QuickOverlayContent(
    container: AppContainer,
    deviceVolume: DeviceVolume,
    routes: QuickAccessRoutes,
    onClose: () -> Unit,
) = OverlayFrame(container, onClose) { active, profiles ->
    val locks by container.settingsStore.locks.collectAsStateWithLifecycle(SettingsLocks())
    val access = settingsAccess(active, profiles, locks)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        focus.requestFocus()
    }
    FullStatusStrip(container)
    val drop = if (interfaceStyle() == InterfaceStyle.NEXT) NEXT_PANEL_DROP else 0.dp
    Box(Modifier.fillMaxSize().padding(top = drop).focusRequester(focus).focusGroup()) {
        QuickAccessHost(container, QuickTab.QUICK_SETTINGS, access, deviceVolume, routes, bottomInset = 0.dp)
    }
}

/** Theme, display scale and Back handling for a window drawn over another app. Closes itself when no profile is active. */
@Composable
internal fun OverlayFrame(
    container: AppContainer,
    onClose: () -> Unit,
    scrimAlpha: Float = OVERLAY_SCRIM_ALPHA,
    content: @Composable BoxScope.(active: ProfileId, profiles: List<Profile>) -> Unit,
) {
    val settings = container.settingsStore
    val display by remember { settings.settings.map { it.display } }.collectAsStateWithLifecycle(DisplaySettings())
    val lowEffects by remember { settings.settings.map { it.lowEffects } }.collectAsStateWithLifecycle(false)
    val active by container.profileSession.personal.collectAsStateWithLifecycle()
    val profile = active
    if (profile == null) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val profiles by settings.profiles.collectAsStateWithLifecycle(emptyList())
    val person = profiles.firstOrNull { it.id == profile } ?: OWNER_SEED
    LauncherDisplay(display, light = lightMode(display, container.weatherRepository.state)) {
        OverwatchTheme {
            CompositionLocalProvider(
                LocalUiSounds provides container.uiSounds,
                LocalAccent provides LocalNextTokens.current.accent(person.accent.color),
                LocalLowEffects provides lowEffects,
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .onKeyEvent { event ->
                            if (event.key != Key.Back) return@onKeyEvent false
                            if (event.type == KeyEventType.KeyUp) onClose()
                            true
                        }
                        .uiSoundKeys()
                        .background(Color.Black.copy(alpha = scrimAlpha)),
                ) {
                    content(profile, profiles)
                }
            }
        }
    }
}
