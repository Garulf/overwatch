package com.garulf.overwatch.stream

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.hardware.input.InputManager
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.CombinedVibration
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.view.Display
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.lifecycleScope
import com.garulf.overwatch.OverwatchApp
import com.garulf.overwatch.games.play.LaunchIntent
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.gamestream.Pairing
import com.garulf.overwatch.gamestream.ServerInfo
import com.garulf.overwatch.gamestream.displayName
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.limelight.binding.audio.AndroidAudioRenderer
import com.limelight.binding.input.KeyboardTranslator
import com.limelight.binding.video.CrashListener
import com.limelight.binding.video.MediaCodecDecoderRenderer
import com.limelight.binding.video.MediaCodecHelper
import com.limelight.binding.video.PerfOverlayListener
import com.limelight.nvstream.NvConnectionListener
import com.limelight.preferences.PreferenceConfiguration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.security.SecureRandom

private const val APP_ID = "appId"
private const val APP_TITLE = "appTitle"
private const val GAME_KEY = "gameKey"
private const val PROFILE = "profile"
private const val ENTRY_TIMEOUT_MS = 5000L
private const val MENU_HOLD_MS = 1000L
private const val RUMBLE_MS = 60_000L
private const val RUMBLE_INTERVAL_MS = 100L
private const val GRACEFUL = 0
private const val NO_VIDEO_TRAFFIC = -100
private const val NO_VIDEO_FRAME = -101
private const val ENDED_EARLY = -102
private const val PROTECTED_CONTENT = -103
private const val FRAME_CONVERSION = -104
private const val MEASURING = "Measuring"
private const val RI_KEY_BYTES = 16
private const val BITRATE_CHECK_MS = 1000L
private const val RECONNECT_DELAY_MS = 1000L
private const val STOP_TIMEOUT_MS = 10_000L
private const val UNBUFFERED_SOURCES = InputDevice.SOURCE_CLASS_BUTTON or InputDevice.SOURCE_CLASS_JOYSTICK or
    InputDevice.SOURCE_CLASS_POINTER or InputDevice.SOURCE_CLASS_TRACKBALL
private val H264_ONLY = DecoderSupport(avc = true, hevc = false, hevcMain10 = false, av1 = false, av1Main10 = false)

fun Context.streamIntent(launch: LaunchIntent.OverwatchStream): Intent =
    Intent(this, StreamActivity::class.java)
        .putExtra(APP_ID, launch.appId)
        .putExtra(APP_TITLE, launch.appName)
        .putExtra(GAME_KEY, launch.gameKey)
        .putExtra(PROFILE, launch.profile.value)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

/** Streams one game from the paired PC, full screen, with Overwatch's own screens around it. */
class StreamActivity : ComponentActivity(), SurfaceHolder.Callback, PerfOverlayListener {
    private val app get() = (application as OverwatchApp).container
    private val main = Handler(Looper.getMainLooper())
    private val random = SecureRandom()

    private var phase by ReportedState<StreamPhase>(StreamPhase.Connecting("Getting ready"), ::updateOverlay)
    private var menuOpen by ReportedState(false, ::updateOverlay)
    private var showStats by ReportedState(false, ::updateOverlay)
    private var poorConnection by ReportedState(false, ::updateOverlay)
    private var statsText by mutableStateOf(MEASURING)
    private var art by mutableStateOf<ImageBitmap?>(null)
    private var backdrops by mutableStateOf<List<Any>>(emptyList())

    private lateinit var appId: String
    private lateinit var appTitle: String
    private lateinit var surfaceView: SurfaceView
    private lateinit var overlay: ComposeView
    private lateinit var input: StreamInput
    private val keyboard = KeyboardTranslator()
    private val rumbleThrottle = RumbleThrottle(RUMBLE_INTERVAL_MS)
    private var rumbleOn = true
    private val wifiLocks by lazy { StreamWifiLocks(getSystemService(WifiManager::class.java)) }
    private var renderer: MediaCodecDecoderRenderer? = null
    private var preferences: PreferenceConfiguration? = null
    private var pending: PendingStart? = null
    private var surface: SurfaceHolder? = null
    private var answer: CompletableDeferred<Boolean>? = null
    private var autoBitrate: AutoBitrate? = null
    private var bitrateJob: Job? = null
    private val reconnects = Reconnects()
    private var link: Link? = null
    private var connected = false
    private var stopping: Thread? = null
    private var leaving = false
    private var swallowBackUp = false
    private var backHeld = false
    private var startedAt = 0L
    private var connectMs = 0L
    private val openMenu = Runnable { openMenu() }

    private class PendingStart(
        val address: String,
        val server: ServerInfo,
        val sessionUrl: String?,
        val plan: StreamPlan,
        val riKey: ByteArray,
        val riKeyId: Int,
        val refreshRate: Float,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra(APP_ID)
        if (savedInstanceState != null || id.isNullOrEmpty()) {
            finish()
            return
        }
        appId = id
        lifecycle.addObserver(app.openPlayers)
        appTitle = intent.getStringExtra(APP_TITLE).orEmpty()
        startedAt = SystemClock.elapsedRealtime()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        input = StreamInput(NativeSink(keyboard), ::menuHold)
        surfaceView = streamSurfaceView(this).apply {
            holder.addCallback(this@StreamActivity)
            setOnCapturedPointerListener { _, event -> input.onMotion(event) }
        }
        overlay = ComposeView(this).apply {
            setContent {
                OverwatchTheme {
                    StreamScreen(
                        phase = phase,
                        title = appTitle,
                        art = art,
                        backdrops = backdrops,
                        imageLoader = app.imageLoader,
                        menuOpen = menuOpen,
                        stats = if (showStats) statsText else null,
                        poorConnection = poorConnection,
                        onAnswer = { yes -> answer?.complete(yes) },
                        onRetry = ::retry,
                        onMenu = ::onMenuChoice,
                        onLeave = ::leave,
                    )
                }
            }
        }
        setContentView(
            FrameLayout(this).apply {
                addView(surfaceView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            },
        )
        window.decorView.windowInsetsController?.hide(WindowInsets.Type.systemBars())
        getSystemService(InputManager::class.java).run {
            registerInputDeviceListener(inputDevices, main)
        }
        loadArt()
        loadBackdrops()
        prepare()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) leave()
    }

    override fun onDestroy() {
        super.onDestroy()
        main.removeCallbacksAndMessages(null)
        if (::input.isInitialized) {
            getSystemService(InputManager::class.java).run {
                unregisterInputDeviceListener(inputDevices)
            }
        }
        stopConnection()
    }

    private fun loadArt() = lifecycleScope.launch {
        val hostId = app.gameHost.config.value?.uniqueId ?: return@launch
        val bytes = runCatching { app.gameHost.appArt(hostId, appId) }.getOrNull() ?: return@launch
        art = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
    }

    private fun loadBackdrops() = lifecycleScope.launch {
        val key = intent.getStringExtra(GAME_KEY) ?: return@launch
        val profile = ProfileId(intent.getStringExtra(PROFILE) ?: return@launch)
        val entry = withTimeoutOrNull(ENTRY_TIMEOUT_MS) { app.gameLibrary.game(key, profile).filterNotNull().first() } ?: return@launch
        backdrops = streamBackdrops(entry, app.artworkStore.observe(profile).first()[key])
    }

    private fun prepare() = lifecycleScope.launch {
        try {
            pending = getReady() ?: return@launch
            startWhenReady()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(launchError(e))
        }
    }

    private suspend fun getReady(): PendingStart? {
        val host = app.gameHost
        val config = host.config.value ?: return failNull(NO_PC)
        val pairing = app.pairingStore.pairing.first() ?: return failNull(pairHowText(config.displayName()))
        val pcName = config.displayName()
        phase = StreamPhase.Connecting("Checking $pcName")
        var state = host.check()
        if (state !is HostState.Awake) {
            if (!host.canWake.value) return failNull("$pcName is asleep or offline.")
            phase = StreamPhase.Waking(pcName)
            if (!host.wakeAndWait()) return failNull("$pcName didn't wake up.")
            state = host.state.value
        }
        val awake = state as? HostState.Awake ?: return failNull("$pcName is asleep or offline.")
        if (!awake.paired) return failNull(pairHowText(pcName))
        var server = awake.info
        val running = server.currentGame
        if (running != null && running != appId) {
            val runningTitle = host.apps.first()?.firstOrNull { it.appId == running }?.title ?: "the game that's running"
            val quit = CompletableDeferred<Boolean>().also { answer = it }
            phase = StreamPhase.AskQuit(runningTitle)
            if (!quit.await()) {
                finish()
                return null
            }
            phase = StreamPhase.Connecting("Quitting $runningTitle")
            if (!host.stopGame()) return failNull("$pcName didn't quit $runningTitle.")
            server = (host.state.value as? HostState.Awake)?.info ?: server
        }
        return openGame(config, pairing, server)
    }

    /** Asks the PC to start the game, or to hand over the stream when the game is already running. */
    private suspend fun openGame(config: GameHostConfig, pairing: Pairing, server: ServerInfo): PendingStart? {
        val pcName = config.displayName()
        val options = app.settingsStore.settings.first().streaming.options
        if (!reconnects.active) showStats = options.showStats
        rumbleOn = options.rumble
        input.rumble = options.rumble
        val display = displayInfo()
        val prefs = rendererPrefs(options).also { preferences = it }
        val size = planStream(options, display, H264_ONLY, server)
        prefs.width = size.width
        prefs.height = size.height
        prefs.fps = size.fps
        val (decoder, support) = withContext(Dispatchers.Default) { probeDecoder(prefs, options.hdr && display.hdr10) }
        if (leaving) return null
        if (support == null) return failNull("This TV has no hardware video decoder Overwatch can use.")
        val lastBitrate = if (reconnects.active) autoBitrate?.currentKbps else null
        val plan = planStream(options, display, support, server).continuingAt(lastBitrate)
        prefs.bitrate = plan.bitrateKbps
        val refreshRate = matchDisplayMode(plan.fps)
        renderer = decoder
        val riKey = ByteArray(RI_KEY_BYTES).also(random::nextBytes)
        val riKeyId = random.nextInt()
        val verb = if (server.currentGame == appId) "resume" else "launch"
        if (!reconnects.active) phase = StreamPhase.Connecting(if (verb == "resume") "Returning to $appTitle" else "Starting $appTitle on $pcName")
        val query = launchQuery(plan, appId, riKey, riKeyId, gamepadMask(), NativeStream.coreLaunchParameters())
        val launched = app.gameStreamApi.launch(config, pairing, verb, query)
        if (!launched.started) return failNull("$pcName didn't start $appTitle.")
        return PendingStart(config.address, server, launched.sessionUrl, plan, riKey, riKeyId, refreshRate)
    }

    /** Asks Android about its decoders, which takes too long for the main thread. Support is null when there is none to use. */
    private fun probeDecoder(prefs: PreferenceConfiguration, hdr: Boolean): Pair<MediaCodecDecoderRenderer, DecoderSupport?> {
        MediaCodecHelper.initialize(this, "")
        val decoder = newRenderer(prefs, hdr)
        if (!decoder.isAvcSupported) return decoder to null
        val support = DecoderSupport(
            avc = true,
            hevc = decoder.isHevcSupported,
            hevcMain10 = decoder.isHevcMain10Hdr10Supported,
            av1 = decoder.isAv1Supported,
            av1Main10 = decoder.isAv1Main10Supported,
        )
        return decoder to support
    }

    private fun newRenderer(prefs: PreferenceConfiguration, hdr: Boolean): MediaCodecDecoderRenderer {
        lateinit var decoder: MediaCodecDecoderRenderer
        val onCrash = CrashListener { main.post { link?.takeIf { it.decoder === decoder }?.decoderFailed() } }
        decoder = MediaCodecDecoderRenderer(this, prefs, onCrash, 0, false, hdr, "", this)
        return decoder
    }

    private fun rendererPrefs(options: StreamOptions) = PreferenceConfiguration().apply {
        videoFormat = when (options.codec) {
            StreamCodec.AUTO -> PreferenceConfiguration.FormatOption.AUTO
            StreamCodec.H264 -> PreferenceConfiguration.FormatOption.FORCE_H264
            StreamCodec.HEVC -> PreferenceConfiguration.FormatOption.FORCE_HEVC
            StreamCodec.AV1 -> PreferenceConfiguration.FormatOption.FORCE_AV1
        }
        framePacing = when (options.pacing) {
            StreamPacing.LOWEST_LATENCY -> PreferenceConfiguration.FRAME_PACING_MIN_LATENCY
            StreamPacing.BALANCED -> PreferenceConfiguration.FRAME_PACING_BALANCED
            StreamPacing.SMOOTHEST -> PreferenceConfiguration.FRAME_PACING_MAX_SMOOTHNESS
        }
        enablePerfOverlay = showStats
        forceRefFrameInvalidation = options.quickRecovery
    }

    private fun displayInfo(): DisplayInfo {
        val display = display ?: return DisplayInfo(1920, 1080, 60f, false)
        val mode = display.mode
        val hdr10 = display.hdrCapabilities?.supportedHdrTypes?.contains(Display.HdrCapabilities.HDR_TYPE_HDR10) == true
        return DisplayInfo(mode.physicalWidth, mode.physicalHeight, mode.refreshRate, hdr10)
    }

    /** Switches to a refresh rate that suits the stream, at the current resolution. Returns the rate the TV will use. */
    private fun matchDisplayMode(fps: Int): Float {
        val display = display ?: return fps.toFloat()
        val current = display.mode
        val sameSize = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .map { RefreshMode(it.modeId, it.refreshRate) }
        val picked = pickMode(RefreshMode(current.modeId, current.refreshRate), sameSize, fps)
        if (picked.id != current.modeId) {
            window.attributes = window.attributes.apply { preferredDisplayModeId = picked.id }
        }
        return picked.refreshRate
    }

    private fun gamepadMask(): Int {
        val pads = InputDevice.getDeviceIds().toList().mapNotNull { InputDevice.getDevice(it) }.count {
            !it.isVirtual && (it.supportsSource(InputDevice.SOURCE_GAMEPAD) || it.supportsSource(InputDevice.SOURCE_JOYSTICK))
        }
        return (1 shl pads.coerceIn(1, 4)) - 1
    }

    private fun startWhenReady() {
        if (leaving) return
        val start = pending ?: return
        val holder = surface ?: return
        val decoder = renderer ?: return
        pending = null
        val opened = Link(decoder).also { link = it }
        autoBitrate = start.plan.autoBitrate?.let { AutoBitrate(it, start.plan.fps) }
        wifiLocks.acquire()
        holder.surface.setFrameRate(start.refreshRate, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE, Surface.CHANGE_FRAME_RATE_ALWAYS)
        decoder.setRenderTarget(holder)
        val audio = AndroidAudioRenderer(this, false)
        if (!reconnects.active) phase = StreamPhase.Connecting("Connecting")
        Thread({
            val result = NativeStream.start(
                opened.ticket, start.address, start.server, start.sessionUrl, start.plan, start.riKey, start.riKeyId,
                decoder.preferredColorSpace, decoder.preferredColorRange, decoder.capabilities,
                decoder, audio, opened,
            )
            if (result != null && result != 0) opened.startFailed()
        }, "stream-start").start()
    }

    private fun stopConnection() {
        bitrateJob?.cancel()
        wifiLocks.release()
        val stopped = link ?: return
        link = null
        stopped.ticket.drop()
        connected = false
        poorConnection = false
        stopped.decoder.prepareForStop()
        input.releaseAll()
        stopRumble()
        stopping = Thread({ NativeStream.stop(stopped.ticket) }, "stream-stop").apply { start() }
    }

    private suspend fun fullyStopped(): Boolean = withContext(Dispatchers.IO) {
        stopping?.join(STOP_TIMEOUT_MS)
        stopping?.isAlive != true
    }

    /** The stream dropped while the game should still be running, so pick it up again if that isn't hopeless. */
    private fun lost(message: String) {
        stopConnection()
        if (!reconnects.tryAgain(SystemClock.elapsedRealtime())) {
            fail(message)
            return
        }
        main.removeCallbacks(openMenu)
        menuOpen = false
        renderer = null
        phase = StreamPhase.Connecting("Stream interrupted, reconnecting")
        lifecycleScope.launch {
            delay(RECONNECT_DELAY_MS)
            try {
                pickUp(message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lost(message)
            }
        }
    }

    private suspend fun pickUp(message: String) {
        if (!fullyStopped()) return fail(message)
        val config = app.gameHost.config.value ?: return fail(NO_PC)
        val pairing = app.pairingStore.pairing.first() ?: return fail(pairHowText(config.displayName()))
        val host = app.gameHost.check() as? HostState.Awake
        if (host == null || !host.paired) return lost(message)
        if (host.info.currentGame != appId) return fail("$appTitle is no longer running on ${config.displayName()}.")
        startedAt = SystemClock.elapsedRealtime()
        pending = openGame(config, pairing, host.info)
        startWhenReady()
    }

    private fun retry() {
        stopConnection()
        renderer = null
        phase = StreamPhase.Connecting("Getting ready")
        prepare()
    }

    private fun leave() {
        if (leaving) return
        leaving = true
        stopConnection()
        finish()
    }

    private fun quitGame() {
        if (leaving) return
        leaving = true
        stopConnection()
        val host = app.gameHost
        app.appScope.launch { runCatching { host.stopGame() } }
        finish()
    }

    private fun failNull(message: String): PendingStart? {
        fail(message)
        return null
    }

    private fun fail(message: String) {
        stopConnection()
        reconnects.settled()
        menuOpen = false
        phase = StreamPhase.Failed(message)
    }

    private fun menuHold(held: Boolean) {
        main.removeCallbacks(openMenu)
        if (held && phase == StreamPhase.Streaming && !menuOpen) main.postDelayed(openMenu, MENU_HOLD_MS)
    }

    private fun openMenu() {
        swallowBackUp = backHeld
        input.cancelHeldBack()
        input.releaseAll()
        menuOpen = true
    }

    private fun onMenuChoice(choice: StreamMenuChoice?) {
        menuOpen = false
        when (choice) {
            StreamMenuChoice.STATS -> toggleStats()
            StreamMenuChoice.DISCONNECT -> leave()
            StreamMenuChoice.QUIT -> quitGame()
            StreamMenuChoice.RESUME, null -> Unit
        }
        if (connected) receiveInputAtOnce()
    }

    private fun toggleStats() {
        showStats = !showStats
        statsText = MEASURING
        preferences?.enablePerfOverlay = showStats
    }

    /**
     * Android holds back stick and mouse movement until the next screen refresh unless the focused view objects.
     * Parents copy the request from the focused view, so it is repeated after focus moves.
     */
    private fun receiveInputAtOnce() {
        surfaceView.requestFocus()
        surfaceView.requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_NONE)
        surfaceView.requestUnbufferedDispatch(UNBUFFERED_SOURCES)
    }

    private fun updateOverlay(): Unit = overlay.showOverlay(overlayNeeded(phase, menuOpen, showStats, poorConnection))

    private fun capturingInput() = phase == StreamPhase.Streaming && !menuOpen

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) backHeld = event.action == KeyEvent.ACTION_DOWN
        if (swallowBackUp && event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) swallowBackUp = false
            return true
        }
        if (capturingInput() && input.onKey(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (capturingInput() && input.onMotion(event)) return true
        return super.dispatchGenericMotionEvent(event)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && connected) surfaceView.requestPointerCapture()
    }

    override fun surfaceCreated(holder: SurfaceHolder) = Unit

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (surface == null) {
            surface = holder
            startWhenReady()
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        surface = null
        stopConnection()
    }

    private fun ui(block: () -> Unit) {
        main.post(block)
    }

    /** Runs on the main thread, as [stopConnection] does, so it never reaches a stopped connection. */
    private fun followTheNetwork() {
        if (!NativeStream.canChangeBitrate()) autoBitrate = null
        val bitrate = autoBitrate ?: return
        bitrateJob = lifecycleScope.launch {
            while (true) {
                bitrate.sample(NativeStream.receiveStats(), SystemClock.elapsedRealtime())?.let(NativeStream::setBitrate)
                delay(BITRATE_CHECK_MS)
            }
        }
    }

    private fun requestRumble(slot: Int, level: RumbleLevel) {
        if (!rumbleOn) return
        when (val step = rumbleThrottle.request(slot, level, SystemClock.uptimeMillis())) {
            is RumbleStep.Apply -> vibrate(slot, step.level)
            is RumbleStep.Wait -> main.postDelayed({ releaseRumble(slot) }, step.delayMs)
            RumbleStep.Ignore -> Unit
        }
    }

    private fun releaseRumble(slot: Int) {
        rumbleThrottle.release(slot, SystemClock.uptimeMillis())?.let { vibrate(slot, it) }
    }

    private fun vibrate(slot: Int, level: RumbleLevel) {
        val deviceId = input.deviceForSlot(slot) ?: return
        val vibrators = InputDevice.getDevice(deviceId)?.vibratorManager ?: return
        if (level.off) {
            vibrators.cancel()
            return
        }
        val ids = vibrators.vibratorIds
        if (ids.isEmpty()) return
        val combined = if (ids.size >= 2) {
            CombinedVibration.startParallel().apply {
                if (level.low > 0) addVibrator(ids[0], oneShot(level.low))
                if (level.high > 0) addVibrator(ids[1], oneShot(level.high))
            }.combine()
        } else {
            CombinedVibration.createParallel(oneShot(maxOf(level.low, level.high)))
        }
        vibrators.vibrate(combined)
    }

    private fun oneShot(amplitude: Int) = VibrationEffect.createOneShot(RUMBLE_MS, amplitude)

    private fun stopRumble() = rumbleThrottle.stopAll().forEach { vibrate(it, RumbleLevel.OFF) }

    /** One connection to the PC. What it reports after it was dropped is ignored. */
    private inner class Link(val decoder: MediaCodecDecoderRenderer) : NvConnectionListener {
        val ticket = ConnectionTicket()
        private val pickingUp = reconnects.active

        private fun ui(block: () -> Unit) {
            main.post { if (link === this) block() }
        }

        private fun couldNotConnect(message: String) = if (pickingUp) lost(message) else fail(message)

        /** Covers the failures that don't belong to a stage. The others have dropped the link by now. */
        fun startFailed() = ui { couldNotConnect("Couldn't connect to your PC.") }

        fun decoderFailed() = ui { lost("This TV's video decoder stopped working.") }

        override fun stageStarting(stage: String) =
            ui { if (!connected && !pickingUp) phase = StreamPhase.Connecting(stageText(stage)) }

        override fun stageComplete(stage: String) = Unit

        override fun stageFailed(stage: String, portFlags: Int, errorCode: Int) =
            ui { couldNotConnect("Couldn't connect to your PC ($stage failed, error $errorCode).") }

        override fun connectionStarted() = ui {
            connected = true
            reconnects.settled()
            connectMs = SystemClock.elapsedRealtime() - startedAt
            phase = StreamPhase.Streaming
            input.announceControllers()
            receiveInputAtOnce()
            surfaceView.requestPointerCapture()
            followTheNetwork()
        }

        override fun connectionTerminated(errorCode: Int) = ui {
            val message = terminationText(errorCode, connected)
            when {
                errorCode == GRACEFUL -> leave()
                worthReconnecting(errorCode, connected, pickingUp) -> lost(message)
                else -> fail(message)
            }
        }

        override fun connectionStatusUpdate(connectionStatus: Int) = ui { poorConnection = connectionStatus != 0 }

        override fun displayMessage(message: String) = ui { fail(message) }

        override fun displayTransientMessage(message: String) = Unit

        override fun rumble(controllerNumber: Short, lowFreqMotor: Short, highFreqMotor: Short) =
            ui { requestRumble(controllerNumber.toInt(), RumbleLevel.of(lowFreqMotor, highFreqMotor)) }

        override fun rumbleTriggers(controllerNumber: Short, leftTrigger: Short, rightTrigger: Short) = Unit

        override fun setHdrMode(enabled: Boolean, hdrMetadata: ByteArray?) = decoder.setHdrMode(enabled, hdrMetadata)

        override fun setMotionEventState(controllerNumber: Short, motionType: Byte, reportRateHz: Short) = Unit

        override fun setControllerLED(controllerNumber: Short, r: Byte, g: Byte, b: Byte) = Unit
    }

    private val inputDevices = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = keyboard.onInputDeviceAdded(deviceId)

        override fun onInputDeviceChanged(deviceId: Int) = keyboard.onInputDeviceChanged(deviceId)

        /** The held keys go first, because releasing them takes the keyboard's layout. */
        override fun onInputDeviceRemoved(deviceId: Int) {
            input.deviceRemoved(deviceId)
            keyboard.onInputDeviceRemoved(deviceId)
        }
    }

    override fun onPerfUpdate(text: String) {
        val rtt = NativeStream.estimatedRttMs()
        val extra = buildString {
            append("Connected in ").append("%.1f".format(connectMs / 1000f)).append(" s")
            if (rtt >= 0) append(" · round trip ").append(rtt).append(" ms")
        }
        val recovery = lossRecoveryText(NativeStream.quickRecovery())
        val packets = packetStatsText(NativeStream.droppedLocally(), NativeStream.repairedPackets())
        ui {
            val bitrate = autoBitrate?.let { autoBitrateText(it.currentKbps, it.range.ceilingKbps) }
            statsText = listOfNotNull(text.trimEnd(), bitrate, packets, recovery, extra).joinToString("\n")
        }
    }
}

private const val NO_PC = "Set up your gaming PC in Settings > Integrations > Moonlight."

private fun pairHowText(pcName: String) = "Pair this TV with $pcName in Settings > Integrations > Moonlight."

private fun launchError(e: Exception): String = when (e) {
    is com.garulf.overwatch.gamestream.GameStreamStatusException -> "Your PC refused to start the game (status ${e.code})."
    is IOException -> "Couldn't reach your PC. Check that it's on and on the same network."
    else -> "Something went wrong starting the stream."
}

/** False when the PC ended the stream on purpose or would only fail the same way again. */
internal fun worthReconnecting(errorCode: Int, wasStreaming: Boolean, pickingUp: Boolean): Boolean = when (errorCode) {
    NO_VIDEO_TRAFFIC, NO_VIDEO_FRAME -> pickingUp
    ENDED_EARLY, PROTECTED_CONTENT, FRAME_CONVERSION -> false
    else -> wasStreaming || pickingUp
}

internal fun packetStatsText(droppedLocally: Long, repaired: Long): String =
    "Packets lost inside the TV: $droppedLocally · repaired: $repaired"

internal fun autoBitrateText(currentKbps: Int, ceilingKbps: Int): String =
    "Bitrate: ${bitrateLabel(currentKbps)}, automatic up to ${ceilingKbps / 1000}"

internal fun lossRecoveryText(quick: Boolean): String = if (quick) "Loss recovery: quick" else "Loss recovery: full picture"

private fun stageText(stage: String): String = "Connecting: ${stage.lowercase()}"

private fun terminationText(errorCode: Int, wasConnected: Boolean): String = when (errorCode) {
    NO_VIDEO_TRAFFIC, NO_VIDEO_FRAME -> "No video arrived from your PC. A firewall may be blocking the stream."
    ENDED_EARLY -> "Your PC ended the stream unexpectedly."
    PROTECTED_CONTENT -> "Your PC stopped the stream because protected content is on screen."
    else -> if (wasConnected) "The connection to your PC was lost (error $errorCode)." else "Couldn't connect to your PC (error $errorCode)."
}
