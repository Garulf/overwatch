package com.garulf.overwatch.update

import android.content.Intent
import com.garulf.overwatch.BuildConfig
import com.garulf.overwatch.notify.NoticePoster
import com.garulf.overwatch.notify.restartRequiredEvent
import com.garulf.overwatch.notify.updateAvailableEvent
import com.garulf.overwatch.notify.updateFailedEvent
import com.garulf.overwatch.notify.updatedEvent
import java.io.File
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

const val AVAILABLE_NOTICE_INTERVAL_MS = 7L * 24 * 60 * 60 * 1000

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
    private val installedName: String = BuildConfig.VERSION_NAME,
    private val retryGateLater: () -> Unit = {},
    private val io: CoroutineContext = Dispatchers.IO,
) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.UpToDate(null))
    private val _askToRestart = MutableStateFlow<Release?>(null)
    private val _confirm = MutableSharedFlow<Intent>(extraBufferCapacity = 1)

    val state: StateFlow<UpdateState> = _state
    val askToRestart: StateFlow<Release?> = _askToRestart
    val confirm: SharedFlow<Intent> = _confirm

    @Volatile
    var autoRestartWhenComplete: Boolean = true

    private val pipelineLock = Mutex()
    private var pipeline: Job? = null

    @Volatile
    private var build: VerifiedBuild? = null

    @Volatile
    private var rejected: UpdateState.Failed? = null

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
        startPipeline(replaceRunning = false) { gateWaitingBuild() }?.join()
    }

    fun apply(onTv: Boolean) {
        val release = _state.value.applicableRelease() ?: return
        personAction { applyRelease(release, onTv) }
    }

    fun restartNow() {
        if (_state.value is UpdateState.Installing) return
        personAction { build?.let { install(it, personInitiated = true) } }
    }

    fun declineRestart() {
        val release = _askToRestart.value ?: (_state.value as? UpdateState.Ready)?.release ?: return
        _askToRestart.value = null
        _state.value = UpdateState.RestartRequired(release)
        scope.launch {
            store.setDeclinedCode(release.version.code)
            notices.post(restartRequiredEvent())
            retryGateLater()
        }
    }

    fun onInstallResult(outcome: InstallOutcome, personInitiated: Boolean) {
        scope.launch {
            val release = (_state.value as? UpdateState.Installing)?.release ?: build?.release ?: return@launch
            when (outcome) {
                InstallOutcome.Success -> Unit
                is InstallOutcome.NeedsUser ->
                    if (personInitiated) _confirm.tryEmit(outcome.confirm) else showAvailable(release, notify = true)
                is InstallOutcome.Failed -> {
                    store.setPersonInstallCode(null)
                    fail(UpdateError.INSTALL, release)
                }
            }
        }
    }

    suspend fun onReplaced(): Boolean {
        notices.post(updatedEvent(installedName))
        withContext(io) { downloader.clear() }
        val personCode = store.personInstallCode()
        store.setPersonInstallCode(null)
        return personCode == installedCode
    }

    fun setChannel(channel: UpdateChannel) {
        scope.launch {
            store.setChannel(channel)
            if (_state.value is UpdateState.Installing) return@launch
            startPipeline(replaceRunning = true) {
                dropPendingUpdate()
                runCheck(manual = true)
            }
        }
    }

    fun setAutoInstall(on: Boolean) {
        scope.launch { store.setAutoInstall(on) }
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

    private suspend fun runCheck(manual: Boolean) {
        val before = _state.value
        if (before is UpdateState.Installing) return
        if (!before.pending) _state.value = UpdateState.Checking
        val prefs = store.prefs.first()
        val result = feed.latest(prefs.channel)
        if (result is FeedResult.Failed) {
            _state.value = if (before.pending) before else UpdateState.UpToDate(store.lastChecked())
            return
        }
        store.setLastChecked(clock())
        val newer = (result as? FeedResult.Found)?.release?.takeIf { it.version.code > installedCode }
        if (newer == null) upToDate() else offer(newer, prefs, manual)
    }

    private suspend fun offer(release: Release, prefs: UpdatePrefs, manual: Boolean) {
        val refused = rejected?.takeIf { !manual && it.release?.version?.code == release.version.code }
        when {
            refused != null -> _state.value = refused
            prefs.autoInstall -> obtain(release, personInitiated = false)?.let { gate(it) }
            else -> showAvailable(release, notify = !manual)
        }
    }

    private suspend fun applyRelease(release: Release, onTv: Boolean) {
        val ready = obtain(release, personInitiated = true) ?: return
        when {
            !onTv -> gate(ready)
            autoRestartWhenComplete -> install(ready, personInitiated = true)
            else -> _state.value = UpdateState.RestartRequired(release)
        }
    }

    private suspend fun obtain(release: Release, personInitiated: Boolean): VerifiedBuild? {
        build?.takeIf { it.code == release.version.code }?.let { reused ->
            if (_state.value !is UpdateState.RestartRequired) _state.value = UpdateState.Ready(release)
            return reused
        }
        build = null
        rejected = null
        _state.value = UpdateState.Downloading(release, 0, release.apk.size + release.dm.size)
        val result = downloader.download(release) { bytes, total ->
            _state.value = UpdateState.Downloading(release, bytes, total)
        }
        return when (result) {
            is DownloadResult.Verified -> VerifiedBuild(release, result.apk, result.dm).also {
                build = it
                _state.value = UpdateState.Ready(release)
            }
            is DownloadResult.Failed -> {
                downloadFailed(release, result, personInitiated)
                null
            }
        }
    }

    private suspend fun downloadFailed(release: Release, failure: DownloadResult.Failed, personInitiated: Boolean) {
        when {
            !failure.retryable -> fail(failure.error, release)
            personInitiated -> _state.value = UpdateState.Failed(failure.error, release)
            else -> _state.value = UpdateState.UpToDate(store.lastChecked())
        }
    }

    private suspend fun gateWaitingBuild() {
        val waiting = build ?: return
        val state = _state.value
        if (state is UpdateState.Ready || state is UpdateState.RestartRequired) gate(waiting)
    }

    private suspend fun gate(ready: VerifiedBuild) {
        when (decide(tv())) {
            GateDecision.INSTALL -> install(ready, personInitiated = false)
            GateDecision.ASK -> {
                askUnlessDeclined(ready)
                retryGateLater()
            }
            GateDecision.WAIT_FOR_SLEEP -> retryGateLater()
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

    private suspend fun install(ready: VerifiedBuild, personInitiated: Boolean) {
        _askToRestart.value = null
        if (personInitiated) store.setPersonInstallCode(ready.code)
        _state.value = UpdateState.Installing(ready.release)
        runCatching { withContext(io) { sessions.commit(ready.apk, ready.dm, personInitiated) } }.onFailure { error ->
            if (error is CancellationException) throw error
            store.setPersonInstallCode(null)
            fail(UpdateError.INSTALL, ready.release)
        }
    }

    private suspend fun showAvailable(release: Release, notify: Boolean) {
        _state.value = UpdateState.Available(release)
        if (notify) notifyAvailableAtMostWeekly(release)
    }

    private suspend fun notifyAvailableAtMostWeekly(release: Release) {
        val now = clock()
        val code = release.version.code
        val last = store.availableNotifiedAt()[code]
        if (last != null && now - last < AVAILABLE_NOTICE_INTERVAL_MS) return
        store.setAvailableNotifiedAt(code, now)
        notices.post(updateAvailableEvent(release.version.name))
    }

    private fun fail(error: UpdateError, release: Release) {
        val failed = UpdateState.Failed(error, release)
        if (error == UpdateError.VERIFY || error == UpdateError.SIGNATURE) rejected = failed
        _state.value = failed
        notices.post(updateFailedEvent(error))
    }

    private suspend fun upToDate() {
        if (build != null) dropBuild()
        _askToRestart.value = null
        _state.value = UpdateState.UpToDate(clock())
    }

    private suspend fun dropPendingUpdate() {
        dropBuild()
        rejected = null
        _askToRestart.value = null
        _state.value = UpdateState.UpToDate(store.lastChecked())
    }

    private suspend fun dropBuild() {
        build = null
        withContext(io) { downloader.clear() }
    }
}

private fun UpdateState.applicableRelease(): Release? = when (this) {
    is UpdateState.Available -> release
    is UpdateState.Ready -> release
    is UpdateState.RestartRequired -> release
    is UpdateState.Failed -> release
    is UpdateState.UpToDate, UpdateState.Checking, is UpdateState.Downloading, is UpdateState.Installing -> null
}
