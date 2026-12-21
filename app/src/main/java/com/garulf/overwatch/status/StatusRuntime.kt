package com.garulf.overwatch.status

import android.app.AppOpsManager
import android.app.NotificationManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.staticCompositionLocalOf
import com.garulf.overwatch.notify.OverwatchNotificationListener
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal val LocalStatusRuntime = staticCompositionLocalOf<StatusRuntime?> { null }

class StatusRuntime(
    private val context: Context,
    private val store: SettingsStore,
    val apps: com.garulf.overwatch.apps.AppRepository,
    private val scope: CoroutineScope,
    profile: Flow<Profile?> = flowOf(null),
    val syncing: StateFlow<Boolean> = MutableStateFlow(false),
) {
    val profile = profile.stateIn(scope, SharingStarted.Eagerly, null)
    val settings = store.settings.map { it.statusBar }
        .stateIn(scope, SharingStarted.Eagerly, StatusSettings())
    val paused = MutableStateFlow(false)
    val homeVisible = MutableStateFlow(false)
    val quickOverlayOpen = MutableStateFlow(false)
    val indicators = MutableStateFlow<List<Indicator>>(emptyList())
    val overlayGranted = MutableStateFlow(false)
    val usageGranted = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)

    internal var overlayHeightPx = 0
    internal val music = context.applicationContext.musicAssistantStatus {
        if (paused.value || MUSIC_ASSISTANT in settings.value.excluded) 0 else overlayHeightPx
    }.stateIn(scope, SharingStarted.Eagerly, MusicStatus())

    private val local by lazy { context.getSharedPreferences("status_receiver", Context.MODE_PRIVATE) }
    val receiverEnabled by lazy { MutableStateFlow(local.getBoolean("enabled", false)) }
    internal val doorbell = kotlinx.coroutines.flow.MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
    internal val camera by lazy { MutableStateFlow(local.getString("camera", "").orEmpty()) }

    internal fun setCamera(url: String) {
        local.edit().putString("camera", url).apply()
        camera.value = url
    }

    val receiverError = MutableStateFlow<String?>(null)

    fun enableReceiver(enabled: Boolean) {
        local.edit().putBoolean("enabled", enabled).apply()
        receiverEnabled.value = enabled
    }

    @Synchronized
    internal fun receiverToken(): String {
        local.getString("token", null)?.let { return it }
        val token = java.util.UUID.randomUUID().toString().replace("-", "")
        local.edit().putString("token", token).apply()
        return token
    }

    fun edit(transform: (StatusSettings) -> StatusSettings) {
        scope.launch { store.updateStatusBar(transform) }
    }

    fun refreshAccess() {
        overlayGranted.value = Settings.canDrawOverlays(context)
        usageGranted.value = context.hasUsageAccess()
    }

    fun syncService(enabled: Boolean) {
        val intent = Intent(context, StatusService::class.java)
        if (enabled) {
            try {
                context.startForegroundService(intent)
            } catch (e: RuntimeException) {
                Log.w("StatusBar", "Cannot start service", e)
                error.value = "Could not start the status bar. Reopen Overwatch to retry."
            }
        } else {
            context.stopService(intent)
            paused.value = false
        }
    }
}

internal fun Context.hasUsageAccess() = getSystemService(AppOpsManager::class.java)
    ?.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED

internal class SceneMonitor(private val context: Context) {
    private val listener = ComponentName(context, OverwatchNotificationListener::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private val usage = context.getSystemService(UsageStatsManager::class.java)
    private var lastPoll = 0L
    private var foreground: String? = null
    private var game = false
    private var lastAudioAt = -10_000L
    private var lastOtherMediaAt = -10_000L

    fun poll(): Scene {
        if (!power.isInteractive) return Scene(blocked = true)
        val active = if (context.hasUsageAccess()) {
            resumedPackage()
        } else {
            lastPoll = 0
            null
        }
        if (active != foreground) {
            foreground = active
            game = active != null && isGame(active)
        }
        val now = android.os.SystemClock.elapsedRealtime()
        updatePlayback(now)
        return Scene(
            active, playing = now - lastAudioAt < 1500, game = game, blocked = active == context.packageName,
            otherMedia = now - lastOtherMediaAt < 1500,
        )
    }

    private fun resumedPackage(): String? {
        val now = System.currentTimeMillis()
        val start = if (lastPoll in 1..now) maxOf(0L, lastPoll - 10_000) else now - 86_400_000
        val events = usage.queryEvents(start, now) ?: return null
        lastPoll = now
        val event = UsageEvents.Event()
        var result = foreground
        while (events.getNextEvent(event)) {
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) result = event.packageName
        }
        return result
    }

    @Suppress("DEPRECATION")
    private fun isGame(pkg: String): Boolean = try {
        val info = context.packageManager.getApplicationInfo(pkg, 0)
        info.category == ApplicationInfo.CATEGORY_GAME || info.flags and ApplicationInfo.FLAG_IS_GAME != 0
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    private fun updatePlayback(now: Long) {
        if (audio.isMusicActive) lastAudioAt = now
        try {
            if (!notifications.isNotificationListenerAccessGranted(listener)) return
            for (controller in sessions.getActiveSessions(listener)) {
                when (controller.playbackState?.state) {
                    PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING,
                    PlaybackState.STATE_FAST_FORWARDING, PlaybackState.STATE_REWINDING -> {
                        lastAudioAt = now
                        if (controller.packageName != MUSIC_ASSISTANT) lastOtherMediaAt = now
                    }
                }
            }
        } catch (_: SecurityException) {
            return
        }
    }
}
