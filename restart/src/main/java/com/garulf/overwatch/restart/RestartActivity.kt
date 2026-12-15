package com.garulf.overwatch.restart

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import android.os.UserManager

private const val LAUNCHER = "com.garulf.overwatch"
private const val TIMEOUT_MS = 60_000L

class RestartActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var listening = false
    private var ready: Messenger? = null
    private val replaced = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.data?.schemeSpecificPart != LAUNCHER) return
            if (hasWindowFocus() && !isFinishing && canReturn() && matchesUpdate()) {
                val home = Intent().setClassName(LAUNCHER, "$LAUNCHER.MainActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                runCatching { startActivity(home) }.onSuccess { return }
            }
            finish()
        }
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ready = intent.getParcelableExtra("ready")
        if (savedInstanceState != null || ready == null || intent.getIntExtra("versionCode", 0) <= 0) {
            finish()
            return
        }
        registerReceiver(replaced, IntentFilter(Intent.ACTION_PACKAGE_REPLACED).apply { addDataScheme("package") })
        listening = true
        handler.postDelayed({ finish() }, TIMEOUT_MS)
        setContentView(RestartView(this))
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        val callback = ready ?: return
        if (!hasFocus) return
        ready = null
        val dismiss = Messenger(Handler(mainLooper) {
            finish()
            true
        })
        val drawn = Runnable {
            if (hasWindowFocus() && !isFinishing && !isDestroyed) {
                try {
                    callback.send(Message.obtain().apply { replyTo = dismiss })
                } catch (_: RemoteException) {
                    finish()
                }
            } else {
                finish()
            }
        }
        val view = window.decorView
        if (view.isHardwareAccelerated) {
            view.viewTreeObserver.registerFrameCommitCallback(drawn)
            view.invalidate()
        } else {
            view.postOnAnimation(drawn)
        }
    }

    private fun canReturn(): Boolean =
        getSystemService(PowerManager::class.java)?.isInteractive == true &&
            getSystemService(UserManager::class.java)?.isUserForeground == true

    @Suppress("DEPRECATION")
    private fun matchesUpdate(): Boolean = try {
        packageManager.getPackageInfo(LAUNCHER, 0).longVersionCode == intent.getIntExtra("versionCode", 0).toLong() &&
            packageManager.checkSignatures(packageName, LAUNCHER) == PackageManager.SIGNATURE_MATCH
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    override fun onDestroy() {
        if (listening) unregisterReceiver(replaced)
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
