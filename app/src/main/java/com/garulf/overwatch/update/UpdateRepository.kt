package com.garulf.overwatch.update

import com.garulf.overwatch.BuildConfig
import com.garulf.overwatch.notify.NoticePoster
import com.garulf.overwatch.notify.OwnEvent
import com.garulf.overwatch.notify.restartRequiredEvent
import com.garulf.overwatch.notify.updateAvailableEvent
import com.garulf.overwatch.notify.updateFailedEvent
import com.garulf.overwatch.notify.updatedEvent
import java.io.Closeable
import java.io.File
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

const val STALE_INSTALL_MS = 10L * 60 * 1000

private class VerifiedBuild(val release: Release, val apk: File, val dm: File) {
    val code: Int get() = release.version.code
}

class UpdateRepository(
    private val feed: ReleaseSource,
    private val downloader: UpdateDownloads,
    private val sessions: InstallSessions,
    private val store: UpdateStore,
    private val tv: () -> TvState,
    private val notices: NoticePoster,
    private val clock: () -> Long,
    private val installedCode: Int,
    private val scope: CoroutineScope,
    private val installAccess: () -> Boolean,
    private val installedName: String = BuildConfig.VERSION_NAME,
    private val retryGateLater: () -> Unit = {},
    private val io: CoroutineContext = Dispatchers.IO,
    private val showRestartScreen: suspend (Int) -> Closeable? = { null },
) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.UpToDate(null))
    private val _askToRestart = MutableStateFlow<Release?>(null)
    private val _confirm = Channel<InstallOutcome.NeedsUser>(Channel.BUFFERED)

    val state: StateFlow<UpdateState> = _state
    val askToRestart: StateFlow<Release?> = _askToRestart
    val confirm: Flow<InstallOutcome.NeedsUser> = _confirm.receiveAsFlow()

    private val _autoRestart = MutableStateFlow(true)
    val autoRestart: StateFlow<Boolean> = _autoRestart

    private val pipelineLock = Mutex()
    private var pipeline: Job? = null

    @Volatile
    private var build: VerifiedBuild? = null

    @Volatile
    private var backgroundDownload: Release? = null

    @Volatile
    private var downloadPostponed = false

    @Volatile
    private var installingSince = 0L
    private var restartScreen: Closeable? = null

    init {
        scope.launch {
            val lastChecked = store.lastChecked()
            _state.compareAndSet(UpdateState.UpToDate(null), UpdateState.UpToDate(lastChecked))
        }
    }

    suspend fun check(manual: Boolean) {
        startPipeline(replaceRunning = false) { runCheck(manual) }?.join()
    }

    suspend fun recheckGate() {
        startPipeline(replaceRunning = false) {
            when {
                build != null -> gateWaitingBuild()
                downloadPostponed && !tv().mayBeStreaming -> runCheck(manual = false)
            }
        }?.join()
    }

    suspend fun retryWaitingBuild() {
        startPipeline(replaceRunning = false) {
            if (build == null) retryDownload() else gateWaitingBuild()
        }?.join()
    }

    suspend fun pauseBackgroundDownload() {
        pipelineLock.withLock {
            val release = backgroundDownload ?: return
            pipeline?.cancelAndJoin()
            postponeDownload(release)
        }
    }

    fun apply(onTv: Boolean) {
        recoverStaleInstall()
        val release = _state.value.applicableRelease() ?: return
        if (onTv) _autoRestart.value = true
        personAction { applyRelease(release, onTv) }
    }

    fun setAutoRestart(on: Boolean) {
        _autoRestart.value = on
    }

    fun dismissError() {
        val failed = _state.value as? UpdateState.Failed ?: return
        scope.launch { _state.compareAndSet(failed, UpdateState.UpToDate(store.lastChecked())) }
    }

    fun restartNow() {
        recoverStaleInstall()
        if (installInFlight()) return
        personAction { build?.let { install(it, personInitiated = true) } }
    }

    fun declineRestart() {
        val release = _askToRestart.value ?: (_state.value as? UpdateState.Ready)?.release ?: return
        _askToRestart.value = null
        _state.value = UpdateState.RestartRequired(release)
        scope.launch { markDeclined(release) }
    }

    fun onInstallResult(outcome: InstallOutcome, personInitiated: Boolean) {
        scope.launch {
            if (outcome != InstallOutcome.Success) dismissRestartScreen()
            if (outcome.endsTheInstall(personInitiated)) store.setPersonInstall(null)
            val release = (_state.value as? UpdateState.Installing)?.release ?: build?.release ?: return@launch
            when (outcome) {
                InstallOutcome.Success -> Unit
                InstallOutcome.Aborted ->
                    if (personInitiated) markDeclined(release) else _state.value = UpdateState.Available(release)
                is InstallOutcome.NeedsUser -> if (personInitiated) {
                    store.setPersonInstall(PersonInstall(release.version.code, clock()))
                    _confirm.trySend(outcome)
                } else {
                    abandonAutomatic(outcome, release)
                }
                is InstallOutcome.Failed -> fail(UpdateError.INSTALL, release)
            }
        }
    }

    suspend fun consumeRestartRequest(): Boolean {
        val press = store.personInstall()
        store.setPersonInstall(null)
        return press != null && press.code == installedCode && clock() - press.pressedAt < STALE_INSTALL_MS
    }

    internal suspend fun clearDownloads(): Boolean = pipelineLock.withLock {
        if (pipeline?.isActive == true || _state.value is UpdateState.Installing || store.personInstall() != null) {
            return@withLock false
        }
        val release = build?.release
        dropBuild()
        _askToRestart.value = null
        if (release != null) _state.value = UpdateState.Available(release)
        true
    }

    /** Updates install while nobody is looking, so each one stays unannounced until [awaitViewer] returns. */
    fun updatedToasts(awaitViewer: suspend () -> Unit): Flow<OwnEvent> =
        store.updateUnannounced.filter { it }.transform {
            awaitViewer()
            emit(updatedEvent(installedName))
            store.setUpdateUnannounced(false)
        }

    suspend fun finishUpdate() {
        store.setUpdateUnannounced(true)
        notices.post(updatedEvent(installedName))
        withContext(io) { downloader.clear() }
    }

    fun confirmUnavailable(request: InstallOutcome.NeedsUser) {
        scope.launch {
            withContext(io) { sessions.abandon(request.sessionId) }
            store.setPersonInstall(null)
            val release = (_state.value as? UpdateState.Installing)?.release ?: build?.release ?: return@launch
            _state.value = UpdateState.Available(release)
        }
    }

    fun setChannel(channel: UpdateChannel) {
        scope.launch {
            if (store.prefs.first().channel == channel) return@launch
            store.setChannel(channel)
            if (installInFlight()) return@launch
            startPipeline(replaceRunning = true) {
                dropPendingUpdate()
                runCheck(manual = true)
            }
        }
    }

    fun setAutoInstall(on: Boolean) {
        scope.launch { store.setAutoInstall(on) }
    }

    fun setInterval(interval: UpdateInterval) {
        scope.launch { store.setInterval(interval) }
    }

    private suspend fun startPipeline(replaceRunning: Boolean, work: suspend () -> Unit): Job? =
        pipelineLock.withLock {
            val running = pipeline?.takeIf { it.isActive }
            when {
                running == null -> Unit
                replaceRunning -> running.cancelAndJoin()
                else -> return null
            }
            scope.launch { work() }.also { pipeline = it }
        }

    private fun personAction(work: suspend () -> Unit) {
        scope.launch { startPipeline(replaceRunning = true, work) }
    }

    private fun installInFlight(): Boolean =
        _state.value is UpdateState.Installing && clock() - installingSince < STALE_INSTALL_MS

    private fun recoverStaleInstall() {
        val installing = _state.value as? UpdateState.Installing ?: return
        if (installInFlight()) return
        dismissRestartScreen()
        val release = installing.release
        val verified = build?.code == release.version.code
        _state.compareAndSet(installing, if (verified) UpdateState.Ready(release) else UpdateState.Available(release))
    }

    private suspend fun runCheck(manual: Boolean) {
        recoverStaleInstall()
        if (installInFlight()) return
        val before = _state.value
        if (!before.pending) _state.value = UpdateState.Checking
        val prefs = store.prefs.first()
        val result = feed.latest(prefs.channel)
        if (result is FeedResult.Failed) {
            _state.value = if (before.pending) before else UpdateState.UpToDate(store.lastChecked())
            if (downloadPostponed) retryGateLater()
            return
        }
        downloadPostponed = false
        store.setLastChecked(clock())
        val newer = (result as? FeedResult.Found)?.release?.takeIf { it.version.code > installedCode }
        if (newer == null) upToDate() else offer(newer, prefs, manual, before)
    }

    private suspend fun offer(release: Release, prefs: UpdatePrefs, manual: Boolean, before: UpdateState) {
        val code = release.version.code
        val waiting = build?.takeIf {
            it.code == code && (before is UpdateState.Ready || before is UpdateState.RestartRequired)
        }
        val rejection = store.rejection()?.takeIf {
            it.code == code && (!manual || it.error == UpdateError.SIGNATURE)
        }
        when {
            waiting != null -> gate(waiting)
            rejection != null -> _state.value = UpdateState.Failed(rejection.error, release)
            prefs.autoInstall && installAccess() ->
                if (manual) {
                    obtain(release, personInitiated = false)?.let { gate(it) }
                } else {
                    obtainInBackground(release)?.let { gate(it, notifyIfWaiting = true) }
                }
            else -> showAvailable(release, notify = !manual)
        }
    }

    /** A download takes the Wi-Fi a stream needs. */
    private suspend fun obtainInBackground(release: Release): VerifiedBuild? {
        val tvState = tv()
        val downloaded = build?.code == release.version.code
        if (!downloaded && tvState.mayBeStreaming) {
            postponeDownload(release)
            if (!tvState.systemUserForeground) notifyAvailableOnce(release)
            return null
        }
        backgroundDownload = release
        return try {
            obtain(release, personInitiated = false).also {
                if (_state.value is UpdateState.Available) postponeDownload(release)
            }
        } finally {
            backgroundDownload = null
        }
    }

    private fun postponeDownload(release: Release) {
        build = null
        _askToRestart.value = null
        _state.value = UpdateState.Available(release)
        downloadPostponed = true
        retryGateLater()
    }

    private suspend fun retryDownload() {
        downloadPostponed = true
        if (tv().mayBeStreaming) retryGateLater() else runCheck(manual = false)
    }

    private suspend fun applyRelease(release: Release, onTv: Boolean) {
        val ready = obtain(release, personInitiated = true) ?: return
        when {
            !onTv -> gate(ready)
            _autoRestart.value -> install(ready, personInitiated = true)
            else -> _state.value = UpdateState.RestartRequired(release)
        }
    }

    private suspend fun obtain(release: Release, personInitiated: Boolean): VerifiedBuild? {
        build?.takeIf { it.code == release.version.code }?.let { reused ->
            if (_state.value !is UpdateState.RestartRequired) _state.value = UpdateState.Ready(release)
            return reused
        }
        build = null
        _state.value = UpdateState.Downloading(release, 0, release.apk.size + release.dm.size)
        val result = downloader.download(release) { bytes, total ->
            _state.value = UpdateState.Downloading(release, bytes, total)
        }
        return when (result) {
            is DownloadResult.Verified -> {
                if (store.rejection()?.code == release.version.code) store.setRejection(null)
                VerifiedBuild(release, result.apk, result.dm).also {
                    build = it
                    downloadPostponed = false
                    _state.value = UpdateState.Ready(release)
                }
            }
            is DownloadResult.Failed -> {
                downloadFailed(release, result, personInitiated)
                null
            }
        }
    }

    private suspend fun downloadFailed(release: Release, failure: DownloadResult.Failed, personInitiated: Boolean) {
        if (!failure.retryable) return fail(failure.error, release)
        val showError = personInitiated || failure.error == UpdateError.DISK_FULL
        _state.value = if (showError) UpdateState.Failed(failure.error, release) else UpdateState.Available(release)
    }

    private suspend fun gateWaitingBuild() {
        val waiting = build ?: return
        val state = _state.value
        if (state is UpdateState.Ready || state is UpdateState.RestartRequired) gate(waiting)
    }

    private suspend fun gate(ready: VerifiedBuild, notifyIfWaiting: Boolean = false) {
        when (decide(tv())) {
            GateDecision.INSTALL ->
                if (installAccess()) install(ready, personInitiated = false) else showAvailable(ready.release, notify = true)
            GateDecision.ASK -> {
                askUnlessDeclined(ready)
                retryGateLater()
            }
            GateDecision.WAIT_FOR_PLAYER -> retryGateLater()
            GateDecision.WAIT_FOR_SLEEP -> {
                retryGateLater()
                if (notifyIfWaiting && store.declinedCode() != ready.code) notifyAvailableOnce(ready.release)
            }
        }
    }

    private suspend fun askUnlessDeclined(ready: VerifiedBuild) {
        if (_state.value !is UpdateState.Ready) return
        if (store.declinedCode() == ready.code) {
            _state.value = UpdateState.RestartRequired(ready.release)
        } else {
            _askToRestart.value = ready.release
        }
    }

    private suspend fun markDeclined(release: Release) {
        _askToRestart.value = null
        _state.value = UpdateState.RestartRequired(release)
        store.setDeclinedCode(release.version.code)
        notices.post(restartRequiredEvent())
        retryGateLater()
    }

    private suspend fun install(ready: VerifiedBuild, personInitiated: Boolean) {
        if (installInFlight()) return
        _askToRestart.value = null
        installingSince = clock()
        _state.value = UpdateState.Installing(ready.release)
        // Keep the handoff and commit together even if another check replaces this job.
        withContext(NonCancellable) {
            try {
                val foreground = personInitiated && decide(tv()) == GateDecision.ASK
                if (foreground) restartScreen = showRestartScreen(ready.code)
                val fallback = foreground && restartScreen == null && decide(tv()) == GateDecision.ASK
                store.setPersonInstall(if (fallback) PersonInstall(ready.code, clock()) else null)
                withContext(io) { sessions.commit(ready.apk, ready.dm, personInitiated) }
            } catch (e: CancellationException) {
                dismissRestartScreen()
                throw e
            } catch (e: Exception) {
                dismissRestartScreen()
                store.setPersonInstall(null)
                fail(if (e is UntrustedRestartApk) UpdateError.RESTART_SIGNATURE else UpdateError.INSTALL, ready.release)
            }
        }
    }

    private fun dismissRestartScreen() {
        restartScreen?.close()
        restartScreen = null
    }

    private suspend fun abandonAutomatic(request: InstallOutcome.NeedsUser, release: Release) {
        withContext(io) { sessions.abandon(request.sessionId) }
        showAvailable(release, notify = true)
    }

    private suspend fun showAvailable(release: Release, notify: Boolean) {
        _state.value = UpdateState.Available(release)
        if (notify) notifyAvailableOnce(release)
    }

    private suspend fun notifyAvailableOnce(release: Release) {
        val code = release.version.code
        if (code in store.availableNotifiedAt()) return
        store.setAvailableNotifiedAt(code, clock())
        notices.post(updateAvailableEvent(release.version.name))
    }

    private suspend fun fail(error: UpdateError, release: Release) {
        if (error == UpdateError.VERIFY || error == UpdateError.SIGNATURE) {
            store.setRejection(Rejection(release.version.code, error))
        }
        _state.value = UpdateState.Failed(error, release)
        notices.post(updateFailedEvent(error))
    }

    private suspend fun upToDate() {
        if (build != null) dropBuild()
        _askToRestart.value = null
        _state.value = UpdateState.UpToDate(clock())
    }

    private suspend fun dropPendingUpdate() {
        dropBuild()
        _askToRestart.value = null
        _state.value = UpdateState.UpToDate(store.lastChecked())
    }

    private suspend fun dropBuild() {
        build = null
        withContext(io) { downloader.clear() }
    }
}

private fun InstallOutcome.endsTheInstall(personInitiated: Boolean): Boolean = when (this) {
    InstallOutcome.Success -> false
    is InstallOutcome.NeedsUser -> !personInitiated
    InstallOutcome.Aborted, is InstallOutcome.Failed -> true
}

private fun UpdateState.applicableRelease(): Release? = when (this) {
    is UpdateState.Available -> release
    is UpdateState.Ready -> release
    is UpdateState.RestartRequired -> release
    is UpdateState.Failed -> release.takeIf { error != UpdateError.SIGNATURE }
    is UpdateState.UpToDate, UpdateState.Checking, is UpdateState.Downloading, is UpdateState.Installing -> null
}
