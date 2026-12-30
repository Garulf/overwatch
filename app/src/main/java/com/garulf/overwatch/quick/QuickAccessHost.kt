package com.garulf.overwatch.quick

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.garulf.overwatch.AppContainer
import com.garulf.overwatch.notify.Notice
import com.garulf.overwatch.settings.SettingsAccess
import com.garulf.overwatch.settings.SettingsArea
import com.garulf.overwatch.settings.ui.SettingsCategory
import com.garulf.overwatch.shell.QuickTab
import com.garulf.overwatch.ui.footer.footerInset
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Where the panel's links lead; the launcher navigates in place, the overlay over another app hands off to the launcher. */
class QuickAccessRoutes(
    val launchSettings: (Intent) -> Unit,
    val openSettings: (SettingsCategory) -> Unit,
    val openNotice: (Notice) -> Unit,
    val onOwnerLocked: () -> Unit,
)

@Composable
fun QuickAccessHost(
    container: AppContainer,
    tab: QuickTab,
    access: SettingsAccess,
    deviceVolume: DeviceVolume,
    routes: QuickAccessRoutes,
    bottomInset: Dp = footerInset(),
) {
    val context = LocalContext.current
    val settings = container.settingsStore
    val secondary = remember(container) { container.managedUsers.secondary }
    val weather by container.weatherRepository.state.collectAsStateWithLifecycle()
    val lowEffects by remember { settings.settings.map { it.lowEffects } }.collectAsStateWithLifecycle(false)
    val notices by container.notificationCenter.notices.collectAsStateWithLifecycle()
    val volume by deviceVolume.level.collectAsStateWithLifecycle(initialValue = remember { deviceVolume.read() })
    val links = remember {
        SystemLink.entries.filterTo(mutableSetOf()) { it.intent().resolveActivity(context.packageManager) != null }
    }
    val network by container.network.collectAsStateWithLifecycle()
    val remote by remember { container.accessories.remoteStatus }.collectAsStateWithLifecycle(null)
    val uiSounds by remember { settings.settings.map { it.uiSounds } }.collectAsStateWithLifecycle(true)
    val status by container.statusRuntime.settings.collectAsStateWithLifecycle()
    val paused by container.statusRuntime.paused.collectAsStateWithLifecycle()
    val homeAssistant by container.homeAssistant.session.collectAsStateWithLifecycle()
    val scope = container.appScope
    val store = remember(context) { QuickPinStore(context.getSharedPreferences("quick_access", Context.MODE_PRIVATE)) }
    var order by remember(store) { mutableStateOf(store.read()) }
    QuickAccessPanel(
        onLaunchSettings = routes.launchSettings,
        initialTab = tab,
        homeAssistant = homeAssistant,
        focusConnections = tab == QuickTab.QUICK_SETTINGS,
        pins = QuickPins(
            order = order,
            save = { next ->
                if (access.canChange(SettingsArea.DEVICE)) {
                    store.save(next)
                    order = next
                } else routes.onOwnerLocked()
            },
            canChooseScenes = access.canChange(SettingsArea.INTEGRATIONS),
            runScene = { key ->
                val profile = container.profileSession.personal.value
                container.homeAssistant.runScene(key, allowed = {
                    profile != null && profile == container.profileSession.personal.value && SCENE_PREFIX + key in store.read()
                }) { message -> Toast.makeText(container.context, message, Toast.LENGTH_SHORT).show() }
            },
        ),
        bottomInset = bottomInset,
        weather = weather,
        lowEffects = lowEffects,
        onLowEffects = { enabled -> scope.launch { settings.setLowEffects(enabled) } },
        onOpenSettings = { routes.openSettings(SettingsCategory.INTEGRATIONS) },
        notices = notices,
        onNotificationsOpened = { scope.launch { container.notificationCenter.markAllSeen() } },
        onOpenNotice = routes.openNotice,
        system = QuickSystemState(
            volume = volume,
            network = network,
            remote = remote,
            devices = container.accessories.devices,
            uiSounds = uiSounds,
            ownerLocked = access.isLocked(SettingsArea.DEVICE),
            appearanceLocked = secondary || access.isLocked(SettingsArea.APPEARANCE),
            availableLinks = links,
            statusBarHidden = paused.takeIf { status.enabled },
        ),
        systemActions = QuickSystemActions(
            setVolume = deviceVolume::set,
            setStatusBarHidden = { container.statusRuntime.paused.value = it },
            setUiSounds = { on -> scope.launch { settings.setUiSounds(on) } },
            openLauncherSettings = { routes.openSettings(SettingsCategory.PROFILES) },
            openDeviceSettings = { routes.openSettings(SettingsCategory.DEVICE) },
            onOwnerLocked = routes.onOwnerLocked,
        ),
    )
}
