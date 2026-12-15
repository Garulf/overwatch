package com.garulf.overwatch.quick

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityEvent
import com.garulf.overwatch.MainActivity

const val ACTION_OPEN_QUICK_SETTINGS = "com.garulf.overwatch.action.OPEN_QUICK_SETTINGS"

/**
 * Android never hands the Home key to apps, so holding Home can only be caught here. A short press is
 * replayed as the system Home action, which accessibility input filtering does not see again.
 */
class HomeKeyService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val hold = HomeHold()
    private val openOnHold = Runnable { if (hold.timerFired()) startActivity(quickSettingsIntent(this)) }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_HOME) return false
        when {
            event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 -> {
                hold.press()
                handler.postDelayed(openOnHold, ViewConfiguration.getLongPressTimeout().toLong())
            }
            event.action == KeyEvent.ACTION_UP -> {
                handler.removeCallbacks(openOnHold)
                if (event.isCanceled) hold.cancel()
                else if (hold.release()) performGlobalAction(GLOBAL_ACTION_HOME)
            }
        }
        return true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() {
        handler.removeCallbacks(openOnHold)
        hold.cancel()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}

private fun quickSettingsIntent(context: Context): Intent =
    Intent(context, MainActivity::class.java)
        .setAction(ACTION_OPEN_QUICK_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
