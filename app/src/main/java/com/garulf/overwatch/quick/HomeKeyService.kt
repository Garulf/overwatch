package com.garulf.overwatch.quick

import android.accessibilityservice.AccessibilityService
import android.os.PowerManager
import android.os.UserManager
import java.time.LocalDateTime
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import androidx.compose.runtime.Composable
import com.garulf.overwatch.MainActivity
import com.garulf.overwatch.OverwatchApp
import com.garulf.overwatch.home.APP_NOT_INSTALLED_MESSAGE
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.remote.Binding
import com.garulf.overwatch.remote.KeyHandler
import com.garulf.overwatch.remote.KeyPresses
import com.garulf.overwatch.remote.PAUSED_MESSAGE
import com.garulf.overwatch.remote.RemoteAction
import com.garulf.overwatch.remote.RemoteKey
import com.garulf.overwatch.remote.globalAction
import com.garulf.overwatch.remote.runDeviceAction
import com.garulf.overwatch.remote.shellEvent
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.shelf.ShelfItem
import com.garulf.overwatch.shell.Page

internal enum class PanelTarget { CLOSE_OVERLAY, LAUNCHER_PANEL, OVERLAY }

/**
 * Overwatch in front opens its own panel; over any other app the panel shows in an overlay so that app keeps running.
 * The same gesture again closes the overlay.
 */
internal fun panelTarget(overlayShowing: Boolean, launcherVisible: Boolean): PanelTarget = when {
    overlayShowing -> PanelTarget.CLOSE_OVERLAY
    launcherVisible -> PanelTarget.LAUNCHER_PANEL
    else -> PanelTarget.OVERLAY
}

class HomeKeyService : AccessibilityService() {
    private val container get() = (application as OverwatchApp).container
    private val controls get() = container.remoteControls
    private val presses = KeyPresses()
    private val handler = Handler(Looper.getMainLooper())
    private val hold = HomeHold()
    private val singleHome = Runnable { goHome() }

    private fun tapHome() {
        if (handler.hasCallbacks(singleHome)) {
            handler.removeCallbacks(singleHome)
            onDoubleTap()
        } else {
            handler.postDelayed(singleHome, ViewConfiguration.getDoubleTapTimeout().toLong())
        }
    }

    private val openOnHold = Runnable { if (hold.timerFired()) onHold() }
    private val deviceVolume by lazy { DeviceVolume(this) }
    private var overlay: QuickOverlayWindow? = null
    private var switcherShowing = false
    private var kidsTimer: Job? = null
    private val phonePress: (RemoteAction) -> Boolean = ::pressFromPhone

    private val routes = QuickAccessRoutes(
        launchSettings = { intent ->
            closeOverlay()
            if (!launchSettings(intent)) toast(SETTINGS_UNAVAILABLE_MESSAGE)
        },
        openSettings = { category -> handOff(LauncherRequest.Settings(category)) },
        openNotice = { notice -> handOff(LauncherRequest.OpenNotice(notice.key)) },
        onOwnerLocked = { toast(OWNER_ONLY_MESSAGE) },
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        onSystemActionsChanged()
        container.homeKeyConnected.value = true
        container.phoneAccess.homeButtonPress = phonePress
        kidsTimer?.cancel()
        kidsTimer = container.appScope.launch {
            val power = getSystemService(PowerManager::class.java)
            val users = getSystemService(UserManager::class.java)
            val child = container.profileSession.child
            child.map { it?.profile }.distinctUntilChanged().collectLatest { profile ->
                if (profile == null) return@collectLatest
                closeOverlay()
                onInterrupt()
                var allowed = false
                while (true) {
                    val rules = child.value?.takeIf { it.profile == profile }?.rules ?: break
                    val next = rules.left(LocalDateTime.now()) > 0
                    if (allowed && !next && !container.statusRuntime.homeVisible.value &&
                        power.isInteractive && users.isUserForeground
                    ) goHome()
                    allowed = next
                    delay(1000)
                }
            }
        }
    }

    override fun onSystemActionsChanged() {
        controls.systemActions.value = systemActions.map { it.id }.toSet()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (container.profileSession.personal.value == null) {
            onInterrupt()
            closeOverlay()
            return false
        }
        val handled = presses.dispatch(event) {
            val key = RemoteKey.from(event)
            val launcher = controls.launcher
            if (launcher != null && key != null) controls.capture(key)?.let { return@dispatch it }
            val mapped = when {
                key == null || overlay != null -> null
                launcher != null -> launcher.handler(key)
                container.statusRuntime.homeVisible.value -> null
                else -> controls.overApp(key, { toast(PAUSED_MESSAGE) }) {
                    if (overlay == null) runShortcut(it)
                }
            }
            if (event.keyCode == KeyEvent.KEYCODE_HOME) homePress(mapped) else mapped
        }
        if (!handled && controls.listening == null && controls.launcher == null) {
            controls.pauseOnBack(event) { toast(PAUSED_MESSAGE) }
        }
        return handled
    }

    private fun homePress(shortPress: KeyHandler?): KeyHandler = { event ->
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                handler.removeCallbacks(openOnHold)
                hold.press()
                handler.postDelayed(openOnHold, ViewConfiguration.getLongPressTimeout().toLong())
            }
            KeyEvent.ACTION_UP -> {
                handler.removeCallbacks(openOnHold)
                if (event.isCanceled) hold.cancel() else if (hold.release()) shortPress?.invoke(event) ?: tapHome()
            }
        }
    }

    private fun runShortcut(binding: Binding) {
        val action = binding.action
        val global = action.globalAction
        when {
            global != null -> if (!performGlobalAction(global)) toast("This TV can't send ${action.label}")
            action == RemoteAction.HOME -> goHome()
            action == RemoteAction.QUICK -> onHold()
            action == RemoteAction.PROFILES || action.shellEvent() != null -> handOff(RemoteShortcut(binding))
            else -> container.runDeviceAction(binding)
        }
    }

    private fun pressFromPhone(action: RemoteAction): Boolean {
        val global = action.globalAction
        when {
            global != null -> return global in controls.systemActions.value && performGlobalAction(global)
            action == RemoteAction.HOME -> goHome()
            action == RemoteAction.QUICK -> onHold()
            action == RemoteAction.MENU -> handOff(LauncherRequest.Menu)
            else -> return false
        }
        return true
    }

    private fun onHold() {
        handler.removeCallbacks(singleHome)
        if (container.profileSession.personal.value == null) return
        when (panelTarget(overlay != null, container.statusRuntime.homeVisible.value)) {
            PanelTarget.CLOSE_OVERLAY -> closeOverlay()
            PanelTarget.LAUNCHER_PANEL -> container.launcherRequests.send(LauncherRequest.QuickSettings)
            PanelTarget.OVERLAY -> showOverlay {
                QuickOverlayContent(container, deviceVolume, routes, onClose = ::closeOverlay)
            }
        }
    }

    private fun onDoubleTap() {
        when (panelTarget(switcherShowing, container.statusRuntime.homeVisible.value)) {
            PanelTarget.CLOSE_OVERLAY -> closeOverlay()
            PanelTarget.LAUNCHER_PANEL -> handOff(LauncherRequest.Switcher)
            PanelTarget.OVERLAY -> {
                showOverlay { SwitcherOverlayContent(container, ::openRecent, ::openPage, onClose = ::closeOverlay) }
                switcherShowing = true
            }
        }
    }

    private fun openRecent(profile: ProfileId, item: ShelfItem) {
        when (val pick = switcherPick(item)) {
            is SwitcherPick.Launch -> {
                closeOverlay()
                container.appScope.launch {
                    val result = container.appLauncher.launch(pick.app, profile)
                    if (result == LaunchResult.NotFound) handler.post { toast(APP_NOT_INSTALLED_MESSAGE) }
                }
            }
            is SwitcherPick.Open -> openPage(pick.page)
            null -> closeOverlay()
        }
    }

    private fun openPage(page: Page) = handOff(LauncherRequest.OpenPage(page))

    private fun goHome() {
        closeOverlay()
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    private fun showOverlay(content: @Composable () -> Unit) {
        closeOverlay()
        val window = QuickOverlayWindow(this)
        overlay = window
        window.open(content)
        container.statusRuntime.quickOverlayOpen.value = true
    }

    private fun closeOverlay() {
        overlay?.close()
        overlay = null
        switcherShowing = false
        container.statusRuntime.quickOverlayOpen.value = false
    }

    private fun handOff(request: LauncherRequest) {
        closeOverlay()
        container.launcherRequests.send(request)
        startSafely(Intent(this, MainActivity::class.java))
    }

    private fun startSafely(intent: Intent): Boolean = try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() {
        handler.removeCallbacks(singleHome)
        presses.clear()
        handler.removeCallbacks(openOnHold)
        hold.cancel()
    }

    override fun onDestroy() {
        kidsTimer?.cancel()
        presses.clear()
        controls.systemActions.value = emptySet()
        container.homeKeyConnected.value = false
        if (container.phoneAccess.homeButtonPress === phonePress) container.phoneAccess.homeButtonPress = null
        handler.removeCallbacksAndMessages(null)
        closeOverlay()
        super.onDestroy()
    }
}
