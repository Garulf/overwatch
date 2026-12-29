package com.garulf.overwatch.status

import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.notify.NoticeTarget
import com.garulf.overwatch.notify.OwnEvent
import kotlinx.coroutines.flow.first
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.OverwatchApp
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.ui.WithInterfaceStyle
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val CHANNEL = "status_bar"

class StatusService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val container get() = (application as OverwatchApp).container
    private val runtime get() = container.statusRuntime
    private var window: StatusWindow? = null
    private val scene = MutableStateFlow(Scene(blocked = true))
    private val visible = MutableStateFlow(VisibleItems())
    private val expiry = MutableStateFlow(0L)
    private var wake: Job? = null

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(CHANNEL, "Status bar", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        startForeground(41, Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Overwatch status bar")
            .setContentText("Manage in Overwatch settings")
            .setOngoing(true).build())
        runtime.error.value = null
        scope.launch {
            container.settingsStore.settings.map { it.statusBar.enabled }.distinctUntilChanged().collect {
                if (!it) stopSelf()
            }
        }
        scope.launch(Dispatchers.IO) {
            runtime.receiverEnabled.collectLatest { enabled ->
                runtime.receiverError.value = null
                if (!enabled) return@collectLatest
                val receiver = StatusReceiver(runtime.receiverToken(), runtime.indicators) {
                    runtime.doorbell.tryEmit(true)
                }
                try {
                    receiver.start()
                    awaitCancellation()
                } catch (e: java.io.IOException) {
                    runtime.receiverError.value = "Could not listen on port $STATUS_PORT. Toggle the receiver to retry."
                } finally {
                    receiver.stop()
                }
            }
        }
        scope.launch {
            runtime.doorbell.collectLatest { ring ->
                val viewer = container.mediaViewer.value ?: return@collectLatest
                val camera = runtime.camera.value
                val power = getSystemService(android.os.PowerManager::class.java)
                fun available() = runtime.overlayGranted.value && runtime.receiverEnabled.value &&
                    power.isInteractive && container.mediaViewer.value == viewer &&
                    container.profileSession.personal.value == viewer && runtime.camera.value == camera
                if (!available() || camera.isBlank()) return@collectLatest
                if (!container.settingsStore.settings.first().noticeFamilies.contains(NoticeFamily.DOORBELL)) return@collectLatest
                if (ring) container.notificationCenter.post(
                    OwnEvent(NoticeFamily.DOORBELL, "front", "Doorbell", "Open live camera", NoticeTarget.Doorbell, toast = false),
                )
                val preview = StatusWindow(this@StatusService)
                try {
                    preview.attach { DoorbellCamera(camera) }
                    preview.show(true)
                    repeat(60) {
                        delay(250)
                        if (!available()) return@collectLatest
                    }
                } catch (_: RuntimeException) {
                    runtime.error.value = "Couldn’t display the doorbell camera."
                } finally {
                    preview.close()
                }
            }
        }
        scope.launch(Dispatchers.IO) {
            val monitor = SceneMonitor(this@StatusService)
            while (isActive) {
                try {
                    runtime.refreshAccess()
                    scene.value = if (runtime.overlayGranted.value) monitor.poll() else Scene(blocked = true)
                } catch (e: RuntimeException) {
                    Log.w("StatusBar", "Cannot read current app or playback", e)
                    scene.value = Scene(blocked = true)
                }
                delay(1000)
            }
        }
        scope.launch {
            runtime.overlayGranted.collect { granted ->
                if (granted) attach() else detach()
            }
        }
        scope.launch {
            visible.map { it.empty }.distinctUntilChanged().collectLatest { hidden ->
                if (hidden) delay(200)
                window?.show(!hidden)
            }
        }
        scope.launch {
            val policy = StatusPolicy()
            val environment = combine(
                scene, runtime.paused, runtime.homeVisible, runtime.quickOverlayOpen, runtime.overlayGranted,
            ) { current, paused, home, quickOverlay, granted ->
                current.copy(blocked = current.blocked || paused || home || quickOverlay || !granted)
            }.combine(runtime.music) { current, music -> current.withMusic(music) }
                .combine(runtime.syncing) { current, syncing -> current.copy(syncing = syncing) }
                .combine(container.profileSession.personal) { current, profile ->
                    current.copy(blocked = current.blocked || profile == null)
                }
            combine(runtime.settings, runtime.indicators, environment, expiry) { settings, items, current, _ ->
                val unknown = settings.excluded.isNotEmpty() && current.foreground == null
                val now = SystemClock.elapsedRealtime()
                val result = policy.evaluate(settings, current.copy(blocked = current.blocked || unknown), items, now)
                wake?.cancel()
                wake = policy.nextExpiry(now)?.let { next ->
                    launch {
                        delay(next - now)
                        expiry.value++
                    }
                }
                result
            }.combine(container.weatherRepository.state) { shown, weather ->
                if (weather.forecast == null) shown.copy(system = shown.system - SystemItem.WEATHER) else shown
            }.collect { visible.value = it }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    private fun attach() {
        if (window != null || !Settings.canDrawOverlays(this)) return
        try {
            val overlay = StatusWindow(this)
            window = overlay
            overlay.attach { Content() }
            overlay.show(!visible.value.empty)
            runtime.error.value = null
        } catch (e: RuntimeException) {
            runtime.error.value = "Android could not display the status bar."
            Log.w("StatusBar", "Could not add overlay", e)
            detach()
        }
    }

    @Composable
    private fun Content() {
        val display by remember { container.settingsStore.settings.map { it.display } }
            .collectAsState(DisplaySettings())
        val config = LocalConfiguration.current
        val density = LocalDensity.current
        val scale = display.uiFactor * display.screenFraction
        val margin = (1f - display.screenFraction) / (2f * scale)
        val settings by runtime.settings.collectAsState()
        val items by runtime.indicators.collectAsState()
        val shown by visible.collectAsState()
        val readings = collectSystemReadings(container)
        CompositionLocalProvider(LocalDensity provides Density(density.density * scale, density.fontScale)) {
            OverwatchTheme {
                WithInterfaceStyle(display.interfaceStyle) {
                    val fade = with(LocalDensity.current) { statusFade().roundToPx() }
                    Column(Modifier.onSizeChanged { runtime.overlayHeightPx = it.height - fade }) {
                        Spacer(Modifier.height((config.screenHeightDp * margin).dp))
                        StatusStrip(settings, items, shown, readings, config.screenWidthDp * margin)
                    }
                }
            }
        }
    }

    private fun detach() {
        window?.close()
        window = null
        runtime.overlayHeightPx = 0
    }

    override fun onDestroy() {
        scope.cancel()
        detach()
        super.onDestroy()
    }
}
