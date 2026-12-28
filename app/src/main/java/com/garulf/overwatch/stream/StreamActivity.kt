package com.garulf.overwatch.stream

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.hardware.input.InputManager
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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
import androidx.lifecycle.Lifecycle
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
import com.limelight.LimeLog
import com.limelight.binding.audio.AndroidAudioRenderer
import com.limelight.binding.input.KeyboardTranslator
import com.limelight.binding.video.CrashListener
import com.limelight.binding.video.MediaCodecDecoderRenderer
import com.limelight.binding.video.MediaCodecHelper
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
import java.security.SecureRandom

private const val APP_ID = "appId"
private const val APP_TITLE = "appTitle"
private const val GAME_KEY = "gameKey"
private const val PROFILE = "profile"
private const val ENTRY_TIMEOUT_MS = 5000L
private const val MENU_HOLD_MS = 1000L
private const val MEASURING = "Measuring"
private const val RI_KEY_BYTES = 16
private const val RECONNECT_DELAY_MS = 1000L
private const val UNBUFFERED_SOURCES = InputDevice.SOURCE_CLASS_BUTTON or InputDevice.SOURCE_CLASS_JOYSTICK or
    InputDevice.SOURCE_CLASS_POINTER or InputDevice.SOURCE_CLASS_TRACKBALL
/** Android otherwise offers every key press and stick movement to the keyboard app first. A stream has no text fields. */
private const val SKIP_KEYBOARD_APP = WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
private val H264_ONLY = DecoderSupport(hevc = false, hevcMain10 = false, av1 = false, av1Main10 = false)

fun Context.streamIntent(launch: LaunchIntent.OverwatchStream): Intent =
    Intent(this, StreamActivity::class.java)
        .putExtra(APP_ID, launch.appId)
        .putExtra(APP_TITLE, launch.appName)
        .putExtra(GAME_KEY, launch.gameKey)
        .putExtra(PROFILE, launch.profile.value)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

/** Streams one game from the paired PC, full screen, with Overwatch's own screens around it. */
class StreamActivity : ComponentActivity(), SurfaceHolder.Callback {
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
    private lateinit var overlayView: ComposeView
    private lateinit var input: StreamInput
    private val keyboard = KeyboardTranslator()
    private val rumble = ControllerRumble(
        vibrate = { slot, level -> input.deviceForSlot(slot)?.let(InputDevice::getDevice)?.vibrate(level) },
        after = { delayMs, block -> main.postDelayed(block, delayMs) },
        direct = { slot, level, onFailed ->
            input.deviceForSlot(slot)?.let { bluetoothRumble.send(it, level, onFailed) } ?: false
        },
    )
    private val bluetoothRumble by lazy { BluetoothRumble(applicationContext, main) }
    private val wifiLocks by lazy { StreamWifiLocks(getSystemService(WifiManager::class.java)) }
    private var renderer: MediaCodecDecoderRenderer? = null
    private var preferences: PreferenceConfiguration? = null
    private var pending: ReadyStream? = null
    private var surface: SurfaceHolder? = null
    private var answer: CompletableDeferred<Boolean>? = null
    private var autoBitrate: AutoBitrate? = null
    private var bitrateJob: Job? = null
    private val reconnects = Reconnects()
    private var runningGame: RunningGame? = null
    private var attempt: Job? = null
    private var recoveryDeadline: Job? = null
    private var compatibility = false
    private var link: Link? = null
    private var connected = false
    private val connections = StreamConnections(NativeStream::stop)
    private var leaving = false
    private var swallowBackUp = false
    private var backHeld = false
    private var startedAt = 0L
    private var connectMs = 0L
    private val openMenu = Runnable { openMenu() }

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
        window.addFlags(SKIP_KEYBOARD_APP)
        input = StreamInput(NativeSink(keyboard), ::menuHold, ::leave)
        bluetoothRumble.open()
        surfaceView = streamSurfaceView(this).apply {
            holder.addCallback(this@StreamActivity)
            setOnCapturedPointerListener { _, event -> capturingInput() && input.onMotion(event) }
        }
        overlayView = ComposeView(this).apply {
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
                addView(overlayView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            },
        )
        window.decorView.windowInsetsController?.hide(WindowInsets.Type.systemBars())
        getSystemService(InputManager::class.java).run {
            registerInputDeviceListener(inputDevices, main)
        }
        loadArt()
        loadBackdrops()
        attempt = prepare()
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
        bluetoothRumble.close()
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
            if (!connections.fullyStopped()) return@launch fail(STILL_STOPPING)
            pending = getReady() ?: return@launch
            startWhenReady()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(launchError(e))
        }
    }

    private class PairedPc(val config: GameHostConfig, val pairing: Pairing) {
        val name = config.displayName()
    }

    /** Tells the viewer what to set up and returns null when there is no PC to stream from. */
    private suspend fun pairedPc(): PairedPc? {
        val config = app.gameHost.config.value ?: return failNull(NO_PC)
        val pairing = app.pairingStore.pairing.first() ?: return failNull(pairHowText(config.displayName()))
        return PairedPc(config, pairing)
    }

    private suspend fun getReady(): ReadyStream? {
        val host = app.gameHost
        val pc = pairedPc() ?: return null
        val pcName = pc.name
        phase = StreamPhase.Connecting("Checking $pcName")
        var state = host.check()
        if (state !is HostState.Awake) {
            if (!host.canWake.value) return failNull("$pcName is asleep or offline.")
            phase = StreamPhase.Waking(pcName)
            if (!host.wakeAndWait()) return failNull("$pcName didn't wake up.")
            state = host.state.value
        }
        val awake = state as? HostState.Awake ?: return failNull("$pcName is asleep or offline.")
        if (!awake.paired || awake.info.uniqueId != pc.pairing.hostUniqueId) return failNull(pairHowText(pcName))
        runningGame = RunningGame(awake.info.uniqueId, appId)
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
        return openGame(pc, server)
    }

    /** Asks the PC to start the game, or to hand over the stream when the game is already running. */
    private suspend fun openGame(pc: PairedPc, server: ServerInfo): ReadyStream? {
        val pcName = pc.name
        val tv = display.streamInfo()
        val saved = app.settingsStore.settings.first().streaming.options
        val options = if (compatibility) saved.compatibilityMode(tv) else saved
        if (!reconnects.active) showStats = options.showStats
        rumble.enabled = options.rumble
        input.rumble = options.rumble
        val prefs = rendererPrefs(options).also { preferences = it }
        val size = planStream(options, tv, H264_ONLY, server)
        prefs.width = size.width
        prefs.height = size.height
        prefs.fps = size.fps
        val (decoder, support) = withContext(Dispatchers.Default) { probeDecoder(prefs, options.hdr && tv.hdr10) }
        if (leaving || recoveryExpired()) return null
        if (support == null) return failNull("This TV has no hardware video decoder Overwatch can use.")
        val lastBitrate = if (reconnects.active) autoBitrate?.currentKbps else null
        val planned = planStream(options, tv, support, server).continuingAt(lastBitrate)
        prefs.bitrate = planned.bitrateKbps
        prefs.sdrTenBit = planned.sdrTenBit
        val refreshRate = window.matchRefreshRate(display, planned.fps)
        val plan = planned.shownAt(refreshRate)
        renderer = decoder
        val riKey = ByteArray(RI_KEY_BYTES).also(random::nextBytes)
        val riKeyId = random.nextInt()
        val verb = if (server.currentGame == appId) "resume" else "launch"
        if (!reconnects.active) phase = StreamPhase.Connecting(if (verb == "resume") "Returning to $appTitle" else "Starting $appTitle on $pcName")
        val query = launchQuery(plan, appId, riKey, riKeyId, gamepadMask(), NativeStream.coreLaunchParameters())
        val launched = app.gameStreamApi.launch(pc.config, pc.pairing, verb, query)
        if (!launched.started) return failNull("$pcName didn't start $appTitle.")
        return ReadyStream(pc.config.address, server, launched.sessionUrl, plan, riKey, riKeyId, refreshRate)
    }

    /** Asks Android about its decoders, which takes too long for the main thread. Support is null when there is none to use. */
    private fun probeDecoder(prefs: PreferenceConfiguration, hdr: Boolean): Pair<MediaCodecDecoderRenderer, DecoderSupport?> {
        MediaCodecHelper.initialize(this, "")
        val decoder = newRenderer(prefs, hdr)
        if (!decoder.isAvcSupported) return decoder to null
        val support = DecoderSupport(
            hevc = decoder.isHevcSupported,
            hevcMain10 = decoder.isHevcMain10Hdr10Supported,
            av1 = decoder.isAv1Supported,
            av1Main10 = decoder.isAv1Main10Supported,
            hevcTenBit = decoder.isHevcTenBitSupported,
            av1TenBit = decoder.isAv1TenBitSupported,
        )
        return decoder to support
    }

    private fun newRenderer(prefs: PreferenceConfiguration, hdr: Boolean): MediaCodecDecoderRenderer {
        lateinit var decoder: MediaCodecDecoderRenderer
        val onCrash = CrashListener { main.post { link?.takeIf { it.decoder === decoder }?.decoderFailed() } }
        decoder = MediaCodecDecoderRenderer(this, prefs, onCrash, 0, false, hdr, "") { text ->
            main.post { link?.takeIf { it.decoder === decoder }?.updateStats(text) }
        }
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
        followDisplay = options.followTv
    }

    private fun gamepadMask(): Int {
        val pads = InputDevice.getDeviceIds().toList().mapNotNull { InputDevice.getDevice(it) }.count {
            !it.isVirtual && (it.supportsSource(InputDevice.SOURCE_GAMEPAD) || it.supportsSource(InputDevice.SOURCE_JOYSTICK))
        }
        return (1 shl pads.coerceIn(1, 4)) - 1
    }

    private fun startWhenReady() {
        if (leaving || recoveryExpired()) return
        val start = pending ?: return
        val holder = surface ?: return
        val decoder = renderer ?: return
        pending = null
        val opened = Link(decoder).also { link = it }
        statsText = MEASURING
        decoder.setOnFirstFrame { opened.picture.decoded() }
        autoBitrate = start.plan.autoBitrate?.let { AutoBitrate(it, start.plan.fps) }
        wifiLocks.acquire()
        holder.surface.setFrameRate(start.refreshRate, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE, Surface.CHANGE_FRAME_RATE_ALWAYS)
        decoder.setRenderTarget(holder)
        if (!reconnects.active) phase = StreamPhase.Connecting("Connecting")
        connections.start({ start.connect(opened.ticket, decoder, opened.audio, opened) }, opened::startFailed)
    }

    private fun stopConnection() {
        main.removeCallbacks(openMenu)
        bitrateJob?.cancel()
        wifiLocks.release()
        val stopped = link ?: return
        link = null
        stopped.picture.cancel()
        stopped.inputAge.text()?.let(LimeLog::info)
        stopped.ticket.drop()
        surfaceView.releasePointerCapture()
        if (connected) ignoreHeldBack()
        connected = false
        poorConnection = false
        stopped.decoder.prepareForStop()
        input.releaseAll()
        rumble.stop()
        connections.stop(stopped.ticket)
    }

    /** The stream dropped while the game should still be running, so pick it up again if that isn't hopeless. */
    private fun lost(message: String, manual: Boolean = false) {
        stopConnection()
        if (leaving) return
        val now = SystemClock.elapsedRealtime()
        if (manual) reconnects.retryManually(now)
        if (!reconnects.tryAgain(now)) return fail(message)
        if (recoveryDeadline == null) {
            recoveryDeadline = lifecycleScope.launch {
                delay(checkNotNull(reconnects.remainingMs(now)))
                fail(message)
            }
        }
        menuOpen = false
        renderer = null
        phase = StreamPhase.Connecting("Stream interrupted, reconnecting")
        attempt = lifecycleScope.launch {
            if (!manual) delay(RECONNECT_DELAY_MS)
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
        if (!connections.fullyStopped()) return fail(message)
        val pc = pairedPc() ?: return
        if (pc.pairing.hostUniqueId != runningGame?.pcId) return fail("The selected PC changed.")
        val host = app.gameHost.check() as? HostState.Awake
        if (host == null || !host.paired) return lost(message)
        if (runningGame?.matches(pc.pairing.hostUniqueId, host.info.uniqueId, host.info.currentGame) != true) {
            return fail("$appTitle is no longer running on ${pc.name}.")
        }
        startedAt = SystemClock.elapsedRealtime()
        pending = openGame(pc, host.info) ?: return
        startWhenReady()
    }

    private fun recoveryExpired(): Boolean {
        if (reconnects.remainingMs(SystemClock.elapsedRealtime()) != 0L) return false
        fail("Couldn't resume $appTitle in time.")
        return true
    }

    private fun finishRecovery() {
        recoveryDeadline?.cancel()
        recoveryDeadline = null
        reconnects.settled()
    }

    private fun cancelAttempt() {
        attempt?.cancel()
        pending = null
        finishRecovery()
    }

    private fun retry(useCompatibility: Boolean) {
        compatibility = useCompatibility
        if (compatibility) {
            autoBitrate = null
            lost("Couldn't resume $appTitle in compatibility mode.", manual = true)
            return
        }
        stopConnection()
        renderer = null
        startedAt = SystemClock.elapsedRealtime()
        phase = StreamPhase.Connecting("Getting ready")
        attempt = prepare()
    }

    private fun leave() {
        if (leaving) return
        leaving = true
        cancelAttempt()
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

    private fun failNull(message: String): Nothing? {
        fail(message)
        return null
    }

    private fun fail(message: String, offerCompatibility: Boolean = false) {
        cancelAttempt()
        stopConnection()
        menuOpen = false
        phase = StreamPhase.Failed(message, offerCompatibility)
    }

    private fun menuHold(held: Boolean) {
        main.removeCallbacks(openMenu)
        if (held && phase == StreamPhase.Streaming && !menuOpen) main.postDelayed(openMenu, MENU_HOLD_MS)
    }

    private fun openMenu() {
        ignoreHeldBack()
        input.releaseAll()
        surfaceView.releasePointerCapture()
        menuOpen = true
    }

    /** Back was pressed for the stream, so letting go of it must not act on the screen that replaced it. */
    private fun ignoreHeldBack() {
        swallowBackUp = backHeld
        input.cancelHeldBack()
    }

    private fun onMenuChoice(choice: StreamMenuChoice?) {
        menuOpen = false
        when (choice) {
            StreamMenuChoice.STATS -> toggleStats()
            StreamMenuChoice.DISCONNECT -> leave()
            StreamMenuChoice.QUIT -> quitGame()
            StreamMenuChoice.RESUME, null -> Unit
        }
        if (connected) {
            receiveInputAtOnce()
            surfaceView.requestPointerCapture()
        }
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

    private fun updateOverlay(): Unit = overlayView.showOverlay(overlayNeeded(phase, menuOpen, showStats, poorConnection))

    private fun capturingInput() = phase == StreamPhase.Streaming && !menuOpen

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        link?.inputAge?.record(event.eventTime)
        if (event.keyCode == KeyEvent.KEYCODE_BACK) backHeld = event.action == KeyEvent.ACTION_DOWN
        if (swallowBackUp && event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) swallowBackUp = false
            return true
        }
        val sentToPc = capturingInput() && input.onKey(event)
        rumble.inputArrived(event.eventTime)
        if (sentToPc) return true
        if (reconnects.active && event.isControllerButton()) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        link?.inputAge?.record(event.eventTime)
        val sentToPc = capturingInput() && input.onMotion(event)
        rumble.inputArrived(event.eventTime)
        if (sentToPc) return true
        return super.dispatchGenericMotionEvent(event)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && connected && !menuOpen) surfaceView.requestPointerCapture()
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
        if (link != null && staysOpen()) lost("The TV stopped showing the stream.") else stopConnection()
    }

    /** Leaving takes the surface away before [onStop] is called, but the lifecycle has already moved on by then. */
    private fun staysOpen() = !leaving && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    /** Samples and sends on a background thread. The ticket keeps both away from a stopped or later connection. */
    private fun followTheNetwork() {
        val ticket = link?.ticket ?: return
        if (!NativeStream.canChangeBitrate()) autoBitrate = null
        val bitrate = autoBitrate ?: return
        val follower = BitrateFollower(
            bitrate,
            measure = { NativeStream.networkSample(ticket) },
            send = { kbps -> NativeStream.setBitrate(ticket, kbps) },
            nowMs = SystemClock::elapsedRealtime,
        )
        bitrateJob = lifecycleScope.launch(Dispatchers.IO) { follower.run() }
    }

    /** One connection to the PC. What it reports after it was dropped is ignored. */
    private inner class Link(val decoder: MediaCodecDecoderRenderer) : NvConnectionListener {
        val ticket = ConnectionTicket()
        val picture = FirstPicture()
        val audio = AndroidAudioRenderer(this@StreamActivity, false)
        val inputAge = InputAge()
        private val pickingUp = reconnects.active
        private val repairShare = RepairShare()

        private fun ui(block: () -> Unit) {
            main.post { if (link === this) block() }
        }

        private fun couldNotConnect(message: String) = if (pickingUp) lost(message) else fail(message)

        /** Covers the failures that don't belong to a stage. The others have dropped the link by now. */
        fun startFailed() = ui { couldNotConnect("Couldn't connect to your PC.") }

        fun decoderFailed() = ui {
            val message = "This TV's video decoder stopped working."
            if (reconnects.repeatedDecoderFailure(SystemClock.elapsedRealtime())) {
                fail(message, offerCompatibility = !compatibility)
            } else {
                lost(message)
            }
        }

        override fun stageStarting(stage: String) =
            ui { if (!connected && !pickingUp) phase = StreamPhase.Connecting(stageText(stage)) }

        override fun stageComplete(stage: String) = Unit

        override fun stageFailed(stage: String, portFlags: Int, errorCode: Int) =
            ui { couldNotConnect("Couldn't connect to your PC ($stage failed, error $errorCode).") }

        override fun connectionStarted() = ui {
            connected = true
            lifecycleScope.launch {
                val decoded = picture.await()
                if (link !== this@Link || recoveryExpired()) return@launch
                if (decoded) play() else couldNotConnect("No picture arrived from your PC.")
            }
        }

        private fun play() {
            finishRecovery()
            connectMs = SystemClock.elapsedRealtime() - startedAt
            phase = StreamPhase.Streaming
            input.announceControllers()
            receiveInputAtOnce()
            surfaceView.requestPointerCapture()
            followTheNetwork()
        }

        fun updateStats(text: String) {
            if (!showStats || phase != StreamPhase.Streaming) return
            lifecycleScope.launch {
                val network = withContext(Dispatchers.Default) { NativeStream.networkStats(ticket) } ?: return@launch
                if (link !== this@Link || !showStats) return@launch
                val bitrate = autoBitrate?.let { autoBitrateText(it.currentKbps, it.range.ceilingKbps) }
                val timing = decoder.frameTiming?.let { frameTimingText(it, decoder.isDisplayFollowed) }
                val repair = NativeStream.sentPackets(ticket)?.let(repairShare::percentSince)?.let(::repairShareText)
                val startup = "First picture in " + "%.1f".format(connectMs / 1000f) + " s"
                statsText = listOfNotNull(text.trimEnd(), timing, bitrate, repair, network, inputAge.text(), audio.stats(), startup).joinToString("\n")
            }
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
            ui { rumble.request(controllerNumber.toInt(), RumbleLevel.of(lowFreqMotor, highFreqMotor)) }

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
}
