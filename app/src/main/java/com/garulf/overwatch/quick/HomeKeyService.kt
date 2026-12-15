package com.garulf.overwatch.quick

import android.accessibilityservice.AccessibilityService
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import com.garulf.overwatch.MainActivity
import com.garulf.overwatch.OverwatchApp

internal enum class HoldTarget { CLOSE_OVERLAY, LAUNCHER_PANEL, OVERLAY }

/** Overwatch in front opens its own panel; over any other app the panel shows in an overlay so that app keeps running. */
internal fun holdTarget(overlayShowing: Boolean, launcherVisible: Boolean): HoldTarget = when {
    overlayShowing -> HoldTarget.CLOSE_OVERLAY
    launcherVisible -> HoldTarget.LAUNCHER_PANEL
    else -> HoldTarget.OVERLAY
}

/**
 * Android never hands the Home key to apps, so holding Home can only be caught here. A short press is
 * replayed as the system Home action, which accessibility input filtering does not see again.
 */
class HomeKeyService : AccessibilityService() {
    private val container get() = (application as OverwatchApp).container
    private val handler = Handler(Looper.getMainLooper())
    private val hold = HomeHold()
    private val openOnHold = Runnable { if (hold.timerFired()) onHold() }
    private val deviceVolume by lazy { DeviceVolume(this) }
    private var overlay: QuickOverlayWindow? = null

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
        container.homeKeyConnected.value = true
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_HOME) return false
        when {
            event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 -> {
                hold.press()
                handler.postDelayed(openOnHold, ViewConfiguration.getLongPressTimeout().toLong())
            }
            event.action == KeyEvent.ACTION_UP -> {
                handler.removeCallbacks(openOnHold)
                if (event.isCanceled) hold.cancel() else if (hold.release()) goHome()
            }
        }
        return true
    }

    private fun onHold() {
        val target = holdTarget(overlay != null, container.statusRuntime.homeVisible.value)
        when (target) {
            HoldTarget.CLOSE_OVERLAY -> closeOverlay()
            HoldTarget.LAUNCHER_PANEL -> container.launcherRequests.send(LauncherRequest.QuickSettings)
            HoldTarget.OVERLAY -> showOverlay()
        }
    }

    private fun goHome() {
        closeOverlay()
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    private fun showOverlay() {
        val window = QuickOverlayWindow(this)
        overlay = window
        window.open { QuickOverlayContent(container, deviceVolume, routes, onClose = ::closeOverlay) }
        container.statusRuntime.quickOverlayOpen.value = true
    }

    private fun closeOverlay() {
        overlay?.close()
        overlay = null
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
        handler.removeCallbacks(openOnHold)
        hold.cancel()
    }

    override fun onDestroy() {
        container.homeKeyConnected.value = false
        handler.removeCallbacksAndMessages(null)
        closeOverlay()
        super.onDestroy()
    }
}
