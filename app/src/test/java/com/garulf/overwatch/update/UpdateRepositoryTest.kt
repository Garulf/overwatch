package com.garulf.overwatch.update

import android.content.Intent
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.notify.NoticePoster
import com.garulf.overwatch.notify.NoticeTarget
import com.garulf.overwatch.notify.OwnEvent
import java.io.Closeable
import java.io.File
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

private const val DAY_MS = 86_400_000L

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateRepositoryTest {
    private val installed = ReleaseVersion("0.23.0", null)
    private val stable = release(ReleaseVersion("0.24.0", null))
    private val beta = release(ReleaseVersion("0.25.0", 1))

    private val feed = FakeFeed()
    private val downloader = FakeDownloader()
    private val sessions = FakeSessions()
    private val posted = mutableListOf<OwnEvent>()
    private val dataStore = MemoryDataStore()
    private val store = UpdateStore(dataStore)
    private var tvState = TvState(screenOn = false, systemUserForeground = true, overwatchVisible = false)
    private var now = 1_000_000L
    private var gateRetries = 0
    private var onTvRead: () -> Unit = {}
    private var installAccess = true
    private var restartScreen: suspend (Int) -> Closeable? = { null }

    private fun TestScope.repository(installedCode: Int = installed.code) = UpdateRepository(
        feed = feed,
        downloader = downloader,
        sessions = sessions,
        store = store,
        tv = { onTvRead(); tvState },
        notices = NoticePoster { posted += it },
        clock = { now },
        installedCode = installedCode,
        installedName = installed.name,
        scope = this,
        installAccess = { installAccess },
        retryGateLater = { gateRetries++ },
        io = StandardTestDispatcher(testScheduler),
        showRestartScreen = { restartScreen(it) },
    ).also { advanceUntilIdle() }

    private fun awake(overwatchVisible: Boolean = false, systemUser: Boolean = true) {
        tvState = TvState(screenOn = true, systemUserForeground = systemUser, overwatchVisible = overwatchVisible)
    }

    private fun openPlayer() {
        tvState = TvState(screenOn = true, systemUserForeground = true, overwatchVisible = false, playerOpen = true)
    }

    @Test
    fun autoInstallsWhenAsleep() = runTest {
        restartScreen = { error("Background updates must not launch the restart screen") }
        feed.found = stable
        val repo = repository()

        repo.check(manual = false)

        assertEquals(listOf(Commit(stable.version, personInitiated = false)), sessions.commits)
        assertEquals(UpdateState.Installing(stable), repo.state.value)
        assertNull(repo.askToRestart.value)
    }

    @Test
    fun autoInstallsWhenAnotherAppIsFocused() = runTest {
        restartScreen = { error("Another app has focus") }
        awake(overwatchVisible = false)
        feed.found = stable
        val repo = repository()

        repo.check(manual = false)

        assertEquals(listOf(Commit(stable.version, personInitiated = false)), sessions.commits)
    }

    @Test
    fun autoAsksWhenOverwatchVisible() = runTest {
        awake(overwatchVisible = true)
        feed.found = stable
        val repo = repository()

        repo.check(manual = false)

        assertEquals(UpdateState.Ready(stable), repo.state.value)
        assertEquals(stable, repo.askToRestart.value)
        assertTrue(sessions.commits.isEmpty())
    }

    @Test
    fun aDownloadedBuildWaitsQuietlyWhileAPlayerIsOpen() = runTest {
        restartScreen = { error("A player is open") }
        awake(overwatchVisible = true)
        feed.found = stable
        val hold = CompletableDeferred<Unit>().also { downloader.hold = it }
        val repo = repository()

        launch { repo.check(manual = true) }
        advanceUntilIdle()
        openPlayer()
        hold.complete(Unit)
        advanceUntilIdle()

        assertTrue(sessions.commits.isEmpty())
        assertEquals(UpdateState.Ready(stable), repo.state.value)
        assertNull(repo.askToRestart.value)
        assertTrue(posted.isEmpty())
        assertEquals(1, gateRetries)

        awake(overwatchVisible = true)
        repo.recheckGate()

        assertTrue(sessions.commits.isEmpty())
        assertEquals(stable, repo.askToRestart.value)
    }

    @Test
    fun automaticDownloadWaitsUntilThePlayerCloses() = runTest {
        openPlayer()
        feed.found = stable
        val repo = repository()

        repo.check(manual = false)

        assertTrue(downloader.downloads.isEmpty())
        assertEquals(UpdateState.Available(stable), repo.state.value)
        assertTrue(posted.isEmpty())
        assertEquals(1, gateRetries)

        awake(overwatchVisible = true)
        repo.retryWaitingBuild()

        assertEquals(listOf(stable.version), downloader.downloads)
        assertEquals(stable, repo.askToRestart.value)
    }

    @Test
    fun aNewerReleaseReplacesTheWaitingBuildAfterThePlayerCloses() = runTest {
        awake(overwatchVisible = true)
        feed.found = stable
        val repo = repository()
        repo.check(manual = false)
        openPlayer()
        feed.found = beta
        repo.check(manual = false)
        assertEquals(listOf(stable.version), downloader.downloads)
        assertNull(repo.askToRestart.value)

        awake(overwatchVisible = true)
        repo.retryWaitingBuild()

        assertEquals(listOf(stable.version, beta.version), downloader.downloads)
        assertEquals(beta, repo.askToRestart.value)
    }

    @Test
    fun aPostponedDownloadStartsWhenThePlayerCloses() = runTest {
        openPlayer()
        feed.found = stable
        val repo = repository()
        repo.check(manual = false)

        repo.recheckGate()
        assertEquals(1, feed.channels.size)
        assertTrue(downloader.downloads.isEmpty())

        awake(overwatchVisible = true)
        repo.recheckGate()

        assertEquals(listOf(stable.version), downloader.downloads)
        assertEquals(stable, repo.askToRestart.value)
    }

    @Test
    fun aPostponedDownloadInstallsWhenTheTvGoesToSleep() = runTest {
        openPlayer()
        feed.found = stable
        val repo = repository()
        repo.check(manual = false)

        tvState = tvState.copy(screenOn = false)
        repo.recheckGate()

        assertEquals(listOf(Commit(stable.version, personInitiated = false)), sessions.commits)
    }

    @Test
    fun aPostponedDownloadKeepsRetryingWhileGitHubIsUnreachable() = runTest {
        openPlayer()
        feed.found = stable
        val repo = repository()
        repo.check(manual = false)
        awake()
        feed.failure = UpdateError.NETWORK

        repo.retryWaitingBuild()
        assertEquals(UpdateState.Available(stable), repo.state.value)
        assertEquals(2, gateRetries)

        val freshProcess = repository()
        freshProcess.retryWaitingBuild()
        assertEquals(3, gateRetries)

        feed.failure = null
        freshProcess.retryWaitingBuild()
        assertEquals(3, gateRetries)
        assertEquals(listOf(Commit(stable.version, personInitiated = false)), sessions.commits)
    }

    @Test
    fun aFailedBackgroundDownloadIsRetried() = runTest {
        awake()
        feed.found = stable
        downloader.result = DownloadResult.Failed(UpdateError.NETWORK, retryable = true)
        val repo = repository()

        repo.check(manual = false)
        assertEquals(1, gateRetries)

        downloader.result = null
        repo.retryWaitingBuild()

        assertEquals(1, gateRetries)
        assertEquals(listOf(Commit(stable.version, personInitiated = false)), sessions.commits)
    }

    @Test
    fun openingAPlayerStopsABackgroundDownload() = runTest {
        awake(overwatchVisible = true)
        feed.found = stable
        downloader.hold = CompletableDeferred()
        val repo = repository()
        launch { repo.check(manual = false) }
        advanceUntilIdle()

        openPlayer()
        repo.pauseBackgroundDownload()

        assertTrue(downloader.cancelled)
        assertEquals(UpdateState.Available(stable), repo.state.value)
        assertEquals(1, gateRetries)

        downloader.hold = null
        awake(overwatchVisible = true)
        repo.recheckGate()

        assertEquals(stable, repo.askToRestart.value)
    }

    @Test
    fun openingAPlayerKeepsADownloadSomeoneAskedFor() = runTest {
        awake(overwatchVisible = true)
        feed.found = stable
        val hold = CompletableDeferred<Unit>().also { downloader.hold = it }
        val repo = repository()
        launch { repo.check(manual = true) }
        advanceUntilIdle()

        openPlayer()
        repo.pauseBackgroundDownload()
        hold.complete(Unit)
        advanceUntilIdle()

        assertFalse(downloader.cancelled)
        assertEquals(UpdateState.Ready(stable), repo.state.value)
    }

    @Test
    fun aCheckDuringAStreamKeepsTheDownloadedBuild() = runTest {
        feed.found = stable
        val repo = repository()
        repo.check(manual = false)
        repo.onInstallResult(InstallOutcome.NeedsUser(Intent(), sessionId = 7), personInitiated = false)
        advanceUntilIdle()
        assertEquals(UpdateState.Available(stable), repo.state.value)

        openPlayer()
        repo.check(manual = false)

        assertEquals(UpdateState.Ready(stable), repo.state.value)
        assertEquals(1, downloader.downloads.size)
    }

    @Test
    fun anUpdateSomeoneAsksForDownloadsWhileAPlayerIsOpen() = runTest {
        openPlayer()
        feed.found = stable
        val repo = repository()

        repo.check(manual = true)

        assertEquals(listOf(stable.version), downloader.downloads)
    }

    @Test
    fun declinedVersionNeverAsksAgain() = runTest {
        awake(overwatchVisible = true)
        feed.found = stable
        val repo = repository()
        repo.check(manual = false)

        repo.declineRestart()
        advanceUntilIdle()

        assertNull(repo.askToRestart.value)
        assertEquals(UpdateState.RestartRequired(stable), repo.state.value)
        assertEquals(stable.version.code, store.declinedCode())
        val notice = posted.single()
        assertEquals("Restart Required", notice.title)
        assertFalse(notice.toast)

        repo.recheckGate()
        assertNull(repo.askToRestart.value)

        val afterRestart = repository()
        afterRestart.check(manual = false)
        assertNull(afterRestart.askToRestart.value)
        assertEquals(UpdateState.RestartRequired(stable), afterRestart.state.value)
        assertTrue(sessions.commits.isEmpty())

        tvState = tvState.copy(screenOn = false)
        afterRestart.recheckGate()
        assertEquals(listOf(Commit(stable.version, personInitiated = false)), sessions.commits)
    }

    @Test
    fun anotherAndroidUserPostponesTheDownloadUntilSleep() = runTest {
        awake(systemUser = false)
        feed.found = stable
        val repo = repository()

        repo.check(manual = false)
        repo.check(manual = false)

        assertEquals(UpdateState.Available(stable), repo.state.value)
        assertTrue(downloader.downloads.isEmpty())
        assertEquals("Update Available", posted.single().title)

        tvState = tvState.copy(screenOn = false)
        repo.recheckGate()

        assertEquals(listOf(Commit(stable.version, personInitiated = false)), sessions.commits)
    }

    @Test
    fun aDownloadedBuildWaitsForSleepWhileAnotherAndroidUserIsActive() = runTest {
        awake(systemUser = false)
        feed.found = stable
        val repo = repository()

        repo.check(manual = true)

        assertEquals(UpdateState.Ready(stable), repo.state.value)
        assertNull(repo.askToRestart.value)
        assertTrue(sessions.commits.isEmpty())
        assertEquals(1, gateRetries)

        repo.check(manual = false)
        assertEquals(1, downloader.downloads.size)

        tvState = tvState.copy(screenOn = false)
        repo.recheckGate()

        assertEquals(listOf(Commit(stable.version, personInitiated = false)), sessions.commits)
    }

    @Test
    fun gateRetryInAFreshProcessReinstallsTheWaitingBuild() = runTest {
        awake(systemUser = false)
        feed.found = stable
        repository().check(manual = false)
        assertTrue(sessions.commits.isEmpty())

        val freshProcess = repository()
        tvState = tvState.copy(screenOn = false)
        freshProcess.retryWaitingBuild()

        assertEquals(listOf(Commit(stable.version, personInitiated = false)), sessions.commits)
    }

    @Test
    fun screenOffRecheckInAFreshProcessMakesNoFeedRequest() = runTest {
        feed.found = stable
        val freshProcess = repository()
        feed.channels.clear()

        freshProcess.recheckGate()

        assertTrue(feed.channels.isEmpty())
        assertTrue(sessions.commits.isEmpty())
    }

    @Test
    fun autoOffNotifiesOncePerReleaseAcrossChecksAndRestarts() = runTest {
        store.setAutoInstall(false)
        feed.found = stable
        val repo = repository()

        repo.check(manual = false)
        assertEquals(UpdateState.Available(stable), repo.state.value)
        assertTrue(downloader.downloads.isEmpty())

        val notice = posted.single()
        assertEquals(NoticeFamily.UPDATES, notice.family)
        assertEquals(NoticeTarget.SoftwareUpdates, notice.target)
        assertEquals("Update Available", notice.title)
        assertEquals("Overwatch 0.24.0 is ready to install", notice.body)

        now += 8 * DAY_MS
        val restarted = repository()
        restarted.check(manual = false)
        assertEquals(1, posted.size)
        assertEquals(UpdateState.Available(stable), restarted.state.value)

        val next = release(ReleaseVersion("0.25.0", null))
        feed.found = next
        restarted.check(manual = false)
        assertEquals(2, posted.size)
        assertEquals("Overwatch 0.25.0 is ready to install", posted.last().body)
        assertEquals(UpdateState.Available(next), restarted.state.value)
        assertTrue(downloader.downloads.isEmpty())
    }

    @Test
    fun applyWithAutoRestartOffStopsAtRestartRequired() = runTest {
        awake(overwatchVisible = true)
        store.setAutoInstall(false)
        feed.found = stable
        val repo = repository()
        repo.check(manual = false)

        repo.apply(onTv = true)
        repo.setAutoRestart(false)
        advanceUntilIdle()

        assertEquals(UpdateState.RestartRequired(stable), repo.state.value)
        assertTrue(sessions.commits.isEmpty())
        assertNull(repo.askToRestart.value)
    }

    @Test
    fun autoRestartDefaultsOnAndResetsOnEachApply() = runTest {
        awake(overwatchVisible = true)
        store.setAutoInstall(false)
        feed.found = stable
        val repo = repository()
        assertTrue(repo.autoRestart.value)
        repo.check(manual = false)

        repo.setAutoRestart(false)
        assertFalse(repo.autoRestart.value)
        repo.apply(onTv = true)

        assertTrue(repo.autoRestart.value)
    }

    @Test
    fun dismissErrorReturnsToUpToDateAndKeepsTheRejection() = runTest {
        feed.found = stable
        downloader.result = DownloadResult.Failed(UpdateError.SIGNATURE, retryable = false)
        val repo = repository()
        repo.check(manual = false)
        assertEquals(UpdateState.Failed(UpdateError.SIGNATURE, stable), repo.state.value)

        repo.dismissError()
        advanceUntilIdle()

        assertEquals(UpdateState.UpToDate(store.lastChecked()), repo.state.value)
        assertEquals(Rejection(stable.version.code, UpdateError.SIGNATURE), store.rejection())
    }

    @Test
    fun dismissErrorLeavesOtherStatesAlone() = runTest {
        store.setAutoInstall(false)
        feed.found = stable
        val repo = repository()
        repo.check(manual = false)

        repo.dismissError()
        advanceUntilIdle()

        assertEquals(UpdateState.Available(stable), repo.state.value)
    }

    @Test
    fun applyOnTvWithAutoRestartInstallsAsPerson() = runTest {
        awake(overwatchVisible = true)
        store.setAutoInstall(false)
        feed.found = stable
        val repo = repository()
        repo.check(manual = false)

        repo.apply(onTv = true)
        advanceUntilIdle()

        assertEquals(listOf(Commit(stable.version, personInitiated = true)), sessions.commits)
        assertEquals(stable.version.code, store.personInstall()?.code)
    }

    @Test
    fun applyFromPhoneGoesThroughTheGate() = runTest {
        awake(overwatchVisible = true)
        store.setAutoInstall(false)
        feed.found = stable
        val repo = repository()
        repo.check(manual = false)

        repo.apply(onTv = false)
        advanceUntilIdle()

        assertEquals(UpdateState.Ready(stable), repo.state.value)
        assertEquals(stable, repo.askToRestart.value)
        assertTrue(sessions.commits.isEmpty())
    }

    @Test
    fun restartNowMarksPersonInstall() = runTest {
        awake(overwatchVisible = true)
        feed.found = stable
        val repo = repository()
        repo.check(manual = false)

        repo.restartNow()
        advanceUntilIdle()

        assertEquals(listOf(Commit(stable.version, personInitiated = true)), sessions.commits)
        assertEquals(stable.version.code, sessions.personCodeAtCommit)
        assertNull(repo.askToRestart.value)
        assertEquals(UpdateState.Installing(stable), repo.state.value)
    }

    @Test
    fun waitsForTheFirstFrameAndLetsOnlyTheCompanionReopenHome() = runTest {
        awake(overwatchVisible = true)
        feed.found = stable
        val drawn = CompletableDeferred<Unit>()
        var dismissed = false
        restartScreen = { code ->
            assertEquals(stable.version.code, code)
            drawn.await()
            Closeable { dismissed = true }
        }
        val repo = repository()
        repo.check(manual = false)
        repo.restartNow()
        advanceUntilIdle()
        assertTrue(sessions.commits.isEmpty())
        assertEquals(UpdateState.Installing(stable), repo.state.value)

        drawn.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(Commit(stable.version, personInitiated = true)), sessions.commits)
        assertNull(sessions.personCodeAtCommit)
        repo.onInstallResult(InstallOutcome.Success, personInitiated = true)
        advanceUntilIdle()
        assertFalse(dismissed)
        assertFalse(repository(installedCode = stable.version.code).consumeRestartRequest())
    }

    @Test
    fun automaticRestartAfterApplyDismissesTheScreenOnInstallFailure() = runTest {
        awake(overwatchVisible = true)
        store.setAutoInstall(false)
        feed.found = stable
        var dismissed = false
        restartScreen = { Closeable { dismissed = true } }
        val repo = repository()
        repo.check(manual = false)
        repo.apply(onTv = true)
        advanceUntilIdle()

        repo.onInstallResult(InstallOutcome.Failed("failed"), personInitiated = true)
        advanceUntilIdle()
        assertTrue(dismissed)
        assertNull(store.personInstall())
        assertEquals(UpdateState.Failed(UpdateError.INSTALL, stable), repo.state.value)
    }

    @Test
    fun returnsToTheLauncherForConfirmationAndRestoresTheFallback() = runTest {
        awake(overwatchVisible = true)
        feed.found = stable
        var dismissed = false
        restartScreen = { Closeable { dismissed = true } }
        val repo = repository()
        repo.check(manual = false)
        repo.restartNow()
        advanceUntilIdle()
        assertNull(store.personInstall())

        val confirm = InstallOutcome.NeedsUser(Intent(), sessionId = 3)
        repo.onInstallResult(confirm, personInitiated = true)
        advanceUntilIdle()
        assertTrue(dismissed)
        assertSame(confirm, repo.confirm.first())
        assertEquals(stable.version.code, store.personInstall()?.code)
    }

    @Test
    fun stopsBeforeCommitOnUntrustedRestartPackage() = runTest {
        awake(overwatchVisible = true)
        feed.found = stable
        restartScreen = { throw UntrustedRestartApk() }
        val repo = repository()
        repo.check(manual = false)
        repo.restartNow()
        advanceUntilIdle()
        assertTrue(sessions.commits.isEmpty())
        assertNull(store.personInstall())
        assertEquals(UpdateState.Failed(UpdateError.RESTART_SIGNATURE, stable), repo.state.value)
    }

    @Test
    fun leavingHomeWhilePreparingDoesNotArmARelaunch() = runTest {
        awake(overwatchVisible = true)
        feed.found = stable
        restartScreen = { awake(overwatchVisible = false); null }
        val repo = repository()
        repo.check(manual = false)
        repo.restartNow()
        advanceUntilIdle()
        assertEquals(1, sessions.commits.size)
        assertNull(store.personInstall())
    }

    @Test
    fun needsUserWhenAutomaticGoesToAvailable() = runTest {
        feed.found = stable
        val repo = repository()
        val confirms = mutableListOf<InstallOutcome.NeedsUser>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { repo.confirm.collect { confirms += it } }
        repo.check(manual = false)

        repo.onInstallResult(InstallOutcome.NeedsUser(Intent(), sessionId = 7), personInitiated = false)
        advanceUntilIdle()

        assertEquals(UpdateState.Available(stable), repo.state.value)
        assertTrue(confirms.isEmpty())
        assertEquals("Update Available", posted.single().title)
        assertEquals(listOf(7), sessions.abandoned)

        repo.apply(onTv = true)
        advanceUntilIdle()
        assertEquals(1, downloader.downloads.size)
        assertEquals(Commit(stable.version, personInitiated = true), sessions.commits.last())

        val confirm = InstallOutcome.NeedsUser(Intent(), sessionId = 8)
        repo.onInstallResult(confirm, personInitiated = true)
        advanceUntilIdle()
        assertEquals(listOf(confirm), confirms)
        assertEquals(listOf(7), sessions.abandoned)
    }

    @Test
    fun withoutInstallAccessAnAutomaticCheckStopsAtAvailable() = runTest {
        installAccess = false
        feed.found = stable
        val repo = repository()

        repo.check(manual = false)

        assertEquals(UpdateState.Available(stable), repo.state.value)
        assertTrue(downloader.downloads.isEmpty())
        assertTrue(sessions.commits.isEmpty())
        assertEquals("Update Available", posted.single().title)

        repo.apply(onTv = true)
        advanceUntilIdle()
        assertEquals(listOf(Commit(stable.version, personInitiated = true)), sessions.commits)
    }

    @Test
    fun withoutInstallAccessAWaitingBuildIsNotCommittedAutomatically() = runTest {
        awake(systemUser = false)
        feed.found = stable
        val repo = repository()
        repo.check(manual = true)
        assertEquals(UpdateState.Ready(stable), repo.state.value)

        installAccess = false
        tvState = tvState.copy(screenOn = false)
        repo.recheckGate()

        assertEquals(UpdateState.Available(stable), repo.state.value)
        assertTrue(sessions.commits.isEmpty())
    }

    @Test
    fun confirmUnavailableClearsThePersonFlagAndShowsAvailable() = runTest {
        awake(overwatchVisible = true)
        feed.found = stable
        val repo = repository()
        repo.check(manual = false)
        repo.restartNow()
        advanceUntilIdle()
        val request = InstallOutcome.NeedsUser(Intent(), sessionId = 9)
        repo.onInstallResult(request, personInitiated = true)
        advanceUntilIdle()

        repo.confirmUnavailable(request)
        advanceUntilIdle()

        assertNull(store.personInstall())
        assertEquals(UpdateState.Available(stable), repo.state.value)
        assertEquals(listOf(9), sessions.abandoned)
    }

    @Test
    fun signatureMismatchFailsAndNotifies() = runTest {
        feed.found = stable
        downloader.result = DownloadResult.Failed(UpdateError.SIGNATURE, retryable = false)
        val repo = repository()

        repo.check(manual = false)

        assertEquals(UpdateState.Failed(UpdateError.SIGNATURE, stable), repo.state.value)
        val notice = posted.single()
        assertEquals("Update failed", notice.title)
        assertEquals(NoticeTarget.SoftwareUpdates, notice.target)

        repo.check(manual = false)
        assertEquals(1, downloader.downloads.size)
        assertEquals(1, posted.size)
    }

    @Test
    fun installFailureFailsAndNotifies() = runTest {
        feed.found = stable
        val repo = repository()
        repo.check(manual = false)

        repo.onInstallResult(InstallOutcome.Failed("INSTALL_FAILED_INSUFFICIENT_STORAGE"), personInitiated = false)
        advanceUntilIdle()

        assertEquals(UpdateState.Failed(UpdateError.INSTALL, stable), repo.state.value)
        assertEquals("Update failed", posted.single().title)
    }

    @Test
    fun networkFailureDoesNotNotify() = runTest {
        store.setLastChecked(500L)
        feed.failure = UpdateError.NETWORK
        val repo = repository()

        repo.check(manual = false)
        assertEquals(UpdateState.UpToDate(500L), repo.state.value)

        feed.failure = null
        feed.found = stable
        downloader.result = DownloadResult.Failed(UpdateError.NETWORK, retryable = true)
        now = 2_000L
        repo.check(manual = false)

        assertEquals(UpdateState.Available(stable), repo.state.value)
        assertTrue(posted.isEmpty())
    }

    @Test
    fun automaticDiskFullShowsTheErrorWithoutNotice() = runTest {
        feed.found = stable
        downloader.result = DownloadResult.Failed(UpdateError.DISK_FULL, retryable = true)
        val repo = repository()

        repo.check(manual = false)

        assertEquals(UpdateState.Failed(UpdateError.DISK_FULL, stable), repo.state.value)
        assertTrue(posted.isEmpty())
    }

    @Test
    fun personDownloadFailureShowsTheErrorWithoutNotice() = runTest {
        store.setAutoInstall(false)
        feed.found = stable
        val repo = repository()
        repo.check(manual = false)
        posted.clear()
        downloader.result = DownloadResult.Failed(UpdateError.NETWORK, retryable = true)

        repo.apply(onTv = true)
        advanceUntilIdle()

        assertEquals(UpdateState.Failed(UpdateError.NETWORK, stable), repo.state.value)
        assertTrue(posted.isEmpty())
    }

    @Test
    fun autoOffKeepsAnAppliedBuildWaiting() = runTest {
        awake(overwatchVisible = true)
        store.setAutoInstall(false)
        feed.found = stable
        val repo = repository()
        repo.check(manual = false)
        repo.apply(onTv = false)
        advanceUntilIdle()
        assertEquals(UpdateState.Ready(stable), repo.state.value)
        val noticesBefore = posted.size

        now += 8 * DAY_MS
        repo.check(manual = false)
        assertEquals(UpdateState.Ready(stable), repo.state.value)
        assertEquals(stable, repo.askToRestart.value)

        repo.declineRestart()
        advanceUntilIdle()
        val afterDecline = posted.size
        now += 8 * DAY_MS
        repo.check(manual = false)
        assertEquals(UpdateState.RestartRequired(stable), repo.state.value)
        assertEquals(afterDecline, posted.size)
        assertEquals(noticesBefore + 1, afterDecline)

        tvState = tvState.copy(screenOn = false)
        repo.check(manual = false)
        assertEquals(listOf(Commit(stable.version, personInitiated = false)), sessions.commits)
        assertEquals(1, downloader.downloads.size)
    }

    @Test
    fun signatureRejectionSurvivesRestartAndManualCheck() = runTest {
        feed.found = stable
        downloader.result = DownloadResult.Failed(UpdateError.SIGNATURE, retryable = false)
        repository().check(manual = false)
        posted.clear()

        val fresh = repository()
        fresh.check(manual = false)
        fresh.check(manual = true)

        assertEquals(UpdateState.Failed(UpdateError.SIGNATURE, stable), fresh.state.value)
        assertEquals(1, downloader.downloads.size)
        assertTrue(posted.isEmpty())
    }

    @Test
    fun verifyRejectionSurvivesRestartButManualCheckRetries() = runTest {
        feed.found = stable
        downloader.result = DownloadResult.Failed(UpdateError.VERIFY, retryable = false)
        repository().check(manual = false)
        posted.clear()

        val fresh = repository()
        fresh.check(manual = false)
        assertEquals(UpdateState.Failed(UpdateError.VERIFY, stable), fresh.state.value)
        assertEquals(1, downloader.downloads.size)
        assertTrue(posted.isEmpty())

        downloader.result = null
        fresh.check(manual = true)
        assertEquals(2, downloader.downloads.size)
        assertEquals(listOf(Commit(stable.version, personInitiated = false)), sessions.commits)
        assertNull(store.rejection())
    }

    @Test
    fun failedResultInAFreshProcessClearsThePersonFlag() = runTest {
        store.setPersonInstall(PersonInstall(stable.version.code, now))
        val repo = repository()

        repo.onInstallResult(InstallOutcome.Failed("gone"), personInitiated = true)
        advanceUntilIdle()

        assertNull(store.personInstall()?.code)
    }

    @Test
    fun abortedResultInAFreshProcessClearsThePersonFlag() = runTest {
        store.setPersonInstall(PersonInstall(stable.version.code, now))
        val repo = repository()

        repo.onInstallResult(InstallOutcome.Aborted, personInitiated = true)
        advanceUntilIdle()

        assertNull(store.personInstall()?.code)
    }

    @Test
    fun personCancellingTheConfirmDialogDeclines() = runTest {
        awake(overwatchVisible = true)
        feed.found = stable
        val repo = repository()
        repo.check(manual = false)
        repo.restartNow()
        advanceUntilIdle()

        repo.onInstallResult(InstallOutcome.Aborted, personInitiated = true)
        advanceUntilIdle()

        assertEquals(UpdateState.RestartRequired(stable), repo.state.value)
        assertEquals(stable.version.code, store.declinedCode())
        assertNull(store.personInstall()?.code)
        assertEquals(listOf("Restart Required"), posted.map { it.title })
    }

    @Test
    fun abortedAutomaticInstallGoesToAvailableSilently() = runTest {
        feed.found = stable
        val repo = repository()
        repo.check(manual = false)

        repo.onInstallResult(InstallOutcome.Aborted, personInitiated = false)
        advanceUntilIdle()

        assertEquals(UpdateState.Available(stable), repo.state.value)
        assertTrue(posted.isEmpty())
        assertNull(store.declinedCode())
    }

    @Test
    fun confirmIntentWaitsForACollector() = runTest {
        awake(overwatchVisible = true)
        feed.found = stable
        val repo = repository()
        repo.check(manual = false)
        repo.restartNow()
        advanceUntilIdle()
        val confirm = InstallOutcome.NeedsUser(Intent(), sessionId = 3)

        repo.onInstallResult(confirm, personInitiated = true)
        advanceUntilIdle()

        assertSame(confirm, repo.confirm.first())
        assertEquals(stable.version.code, store.personInstall()?.code)
        assertTrue(sessions.abandoned.isEmpty())
    }

    @Test
    fun unresolvedPersonInstallRecoversAfterTenMinutes() = runTest {
        assertEquals(10L * 60 * 1000, STALE_INSTALL_MS)
        awake(overwatchVisible = true)
        feed.found = stable
        val repo = repository()
        repo.check(manual = false)
        repo.restartNow()
        advanceUntilIdle()
        assertEquals(1, sessions.commits.size)

        now += STALE_INSTALL_MS - 1
        repo.restartNow()
        advanceUntilIdle()
        repo.check(manual = false)
        assertEquals(1, sessions.commits.size)
        assertEquals(UpdateState.Installing(stable), repo.state.value)

        now += 1
        repo.restartNow()
        advanceUntilIdle()
        assertEquals(2, sessions.commits.size)

        now += STALE_INSTALL_MS
        repo.check(manual = false)
        assertEquals(UpdateState.Ready(stable), repo.state.value)
        assertEquals(stable, repo.askToRestart.value)

        now += STALE_INSTALL_MS
        repo.apply(onTv = true)
        advanceUntilIdle()
        assertEquals(3, sessions.commits.size)
        assertEquals(1, downloader.downloads.size)
    }

    @Test
    fun restartNowDuringAGateCommitDoesNotCommitTwice() = runTest {
        awake(systemUser = false)
        feed.found = stable
        val repo = repository()
        repo.check(manual = true)
        tvState = tvState.copy(screenOn = false)
        onTvRead = {
            onTvRead = {}
            repo.restartNow()
        }

        repo.recheckGate()
        advanceUntilIdle()

        assertEquals(listOf(Commit(stable.version, personInitiated = false)), sessions.commits)
        assertEquals(UpdateState.Installing(stable), repo.state.value)
    }

    @Test
    fun leavingBetaDropsPendingBeta() = runTest {
        awake(systemUser = false)
        store.setChannel(UpdateChannel.BETA)
        feed.byChannel = mapOf(UpdateChannel.BETA to beta)
        val repo = repository()
        repo.check(manual = true)
        assertEquals(UpdateState.Ready(beta), repo.state.value)

        repo.setChannel(UpdateChannel.STABLE)
        advanceUntilIdle()

        assertEquals(UpdateState.UpToDate(now), repo.state.value)
        assertEquals(UpdateChannel.STABLE, feed.channels.last())
        assertEquals(1, downloader.clears)
        assertTrue(sessions.commits.isEmpty())
    }

    @Test
    fun channelChangeCancelsInFlightDownload() = runTest {
        store.setChannel(UpdateChannel.BETA)
        feed.byChannel = mapOf(UpdateChannel.BETA to beta, UpdateChannel.STABLE to stable)
        val repo = repository()
        val hold = CompletableDeferred<Unit>()
        downloader.hold = hold
        launch { repo.check(manual = false) }
        advanceUntilIdle()
        assertEquals(UpdateState.Downloading(beta, 0, beta.apk.size + beta.dm.size), repo.state.value)

        downloader.hold = null
        repo.setChannel(UpdateChannel.STABLE)
        advanceUntilIdle()

        assertTrue(downloader.cancelled)
        assertEquals(listOf(beta.version, stable.version), downloader.downloads)
        assertEquals(listOf(Commit(stable.version, personInitiated = false)), sessions.commits)
        assertEquals(UpdateChannel.STABLE, store.prefs.first().channel)
    }

    @Test
    fun canReopenOnceBeforeClearingDownloadsAndPostingTheNotice() = runTest {
        store.setPersonInstall(PersonInstall(installed.code, now))
        val repo = repository()

        assertTrue(repo.consumeRestartRequest())

        assertNull(store.personInstall()?.code)
        assertFalse(repo.consumeRestartRequest())
        assertEquals(0, downloader.clears)
        assertTrue(posted.isEmpty())
        repo.finishUpdate()
        assertEquals(1, downloader.clears)
        val notice = posted.single()
        assertEquals("Overwatch updated", notice.title)
        assertEquals("Now on 0.23.0", notice.body)
    }

    @Test
    fun updateAppliedAsleepToastsOnceSomeoneIsWatching() = runTest {
        repository().finishUpdate()
        val restarted = repository()
        val viewer = CompletableDeferred<Unit>()
        val toasts = mutableListOf<OwnEvent>()
        backgroundScope.launch { restarted.updatedToasts { viewer.await() }.collect { toasts += it } }
        advanceUntilIdle()
        assertTrue(toasts.isEmpty())

        viewer.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("Now on 0.23.0"), toasts.map { it.body })
        backgroundScope.launch { restarted.updatedToasts {}.collect { toasts += it } }
        advanceUntilIdle()
        assertEquals(1, toasts.size)
    }

    @Test
    fun leavingBeforeTheUpdatedToastKeepsItForNextTime() = runTest {
        val repo = repository()
        repo.finishUpdate()
        val toasts = mutableListOf<OwnEvent>()
        val firstVisit = launch { repo.updatedToasts { awaitCancellation() }.collect { toasts += it } }
        advanceUntilIdle()
        firstVisit.cancel()

        backgroundScope.launch { repo.updatedToasts {}.collect { toasts += it } }
        advanceUntilIdle()

        assertEquals(1, toasts.size)
    }

    @Test
    fun updateFinishedWhileWatchingToastsToo() = runTest {
        val repo = repository()
        val toasts = mutableListOf<OwnEvent>()
        backgroundScope.launch { repo.updatedToasts {}.collect { toasts += it } }
        advanceUntilIdle()
        assertTrue(toasts.isEmpty())

        repo.finishUpdate()
        advanceUntilIdle()

        assertEquals(1, toasts.size)
    }

    @Test
    fun replacedAfterAutomaticInstallDoesNotReopen() = runTest {
        awake(overwatchVisible = true)
        feed.found = stable
        val repo = repository()
        repo.check(manual = false)
        repo.restartNow()
        advanceUntilIdle()
        assertEquals(stable.version.code, store.personInstall()?.code)

        now += STALE_INSTALL_MS
        tvState = tvState.copy(screenOn = false)
        repo.check(manual = false)
        assertEquals(Commit(stable.version, personInitiated = false), sessions.commits.last())
        assertNull(store.personInstall())

        assertFalse(repository(installedCode = stable.version.code).consumeRestartRequest())
    }

    @Test
    fun replacedLongAfterThePressDoesNotReopen() = runTest {
        store.setPersonInstall(PersonInstall(installed.code, now))
        now += STALE_INSTALL_MS
        val repo = repository()

        assertFalse(repo.consumeRestartRequest())
    }

    @Test
    fun changingIntervalKeepsThePendingReleaseAndDoesNotRunAnotherCheck() = runTest {
        store.setAutoInstall(false)
        feed.found = stable
        val repo = repository()
        repo.check(manual = false)

        repo.setInterval(UpdateInterval.HOUR_1)
        advanceUntilIdle()

        assertEquals(UpdateInterval.HOUR_1, store.prefs.first().interval)
        assertEquals(UpdateState.Available(stable), repo.state.value)
        assertEquals(listOf(UpdateChannel.STABLE), feed.channels)
        assertEquals(1, posted.size)
        assertTrue(downloader.downloads.isEmpty())
    }

    @Test
    fun settingTheSameChannelChangesNothing() = runTest {
        awake(systemUser = false)
        feed.found = stable
        val repo = repository()
        repo.check(manual = true)
        val requests = feed.channels.size

        repo.setChannel(UpdateChannel.STABLE)
        advanceUntilIdle()

        assertEquals(UpdateState.Ready(stable), repo.state.value)
        assertEquals(requests, feed.channels.size)
        assertEquals(0, downloader.clears)
    }

    @Test
    fun applyNeverRetriesASignerRejectedBuild() = runTest {
        feed.found = stable
        downloader.result = DownloadResult.Failed(UpdateError.SIGNATURE, retryable = false)
        val repo = repository()
        repo.check(manual = false)

        repo.apply(onTv = true)
        repo.apply(onTv = false)
        advanceUntilIdle()

        assertEquals(1, downloader.downloads.size)
        assertEquals(UpdateState.Failed(UpdateError.SIGNATURE, stable), repo.state.value)
    }

    @Test
    fun neverOffersOlderOrSameCode() = runTest {
        store.setAutoInstall(false)
        val repo = repository()

        feed.found = release(installed)
        repo.check(manual = false)
        assertEquals(UpdateState.UpToDate(now), repo.state.value)

        feed.found = release(ReleaseVersion("0.22.5", null))
        repo.check(manual = false)
        assertEquals(UpdateState.UpToDate(now), repo.state.value)

        feed.found = release(ReleaseVersion("0.23.0", 4))
        repo.check(manual = false)
        assertEquals(UpdateState.UpToDate(now), repo.state.value)

        assertTrue(downloader.downloads.isEmpty())
        assertTrue(posted.isEmpty())
        assertEquals(now, store.lastChecked())
    }

    @Test
    fun pendingStatesRaiseTheBadge() {
        assertTrue(UpdateState.Available(stable).pending)
        assertTrue(UpdateState.Downloading(stable, 1, 2).pending)
        assertTrue(UpdateState.Ready(stable).pending)
        assertTrue(UpdateState.Installing(stable).pending)
        assertTrue(UpdateState.RestartRequired(stable).pending)
        assertFalse(UpdateState.UpToDate(null).pending)
        assertFalse(UpdateState.Checking.pending)
        assertFalse(UpdateState.Failed(UpdateError.VERIFY, stable).pending)
    }

    private fun release(version: ReleaseVersion): Release {
        val base = "https://example.invalid/".toHttpUrl()
        return Release(
            version = version,
            title = version.name,
            notes = "",
            publishedAt = Instant.EPOCH,
            apk = Asset("overwatch-${version.name}.apk", base.resolve("apk")!!, 4_000),
            dm = Asset("overwatch-${version.name}.dm", base.resolve("dm")!!, 1_000),
            sums = Asset("SHA256SUMS", base.resolve("sums")!!, 0),
        )
    }

    private data class Commit(val version: ReleaseVersion, val personInitiated: Boolean)

    private class FakeFeed : ReleaseSource {
        var found: Release? = null
        var byChannel: Map<UpdateChannel, Release>? = null
        var failure: UpdateError? = null
        val channels = mutableListOf<UpdateChannel>()

        override suspend fun latest(channel: UpdateChannel): FeedResult {
            channels += channel
            failure?.let { return FeedResult.Failed(it) }
            val release = byChannel?.let { it[channel] } ?: found
            return release?.let { FeedResult.Found(it) } ?: FeedResult.Nothing
        }
    }

    private class FakeDownloader : UpdateDownloads {
        var result: DownloadResult? = null
        var hold: CompletableDeferred<Unit>? = null
        var cancelled = false
        var clears = 0
        val downloads = mutableListOf<ReleaseVersion>()

        override suspend fun download(release: Release, progress: (Long, Long) -> Unit): DownloadResult {
            downloads += release.version
            progress(0, release.apk.size + release.dm.size)
            try {
                hold?.await()
            } catch (e: CancellationException) {
                cancelled = true
                throw e
            }
            return result ?: DownloadResult.Verified(File("${release.version.name}.apk"), File("${release.version.name}.dm"))
        }

        override fun clear() {
            clears++
        }
    }

    private inner class FakeSessions : InstallSessions {
        val commits = mutableListOf<Commit>()
        val abandoned = mutableListOf<Int>()
        var personCodeAtCommit: Int? = null

        override fun commit(apk: File, dm: File, personInitiated: Boolean) {
            val version = parseVersionName(apk.name.removeSuffix(".apk"))!!
            personCodeAtCommit = runBlocking { store.personInstall()?.code }
            commits += Commit(version, personInitiated)
        }

        override fun abandon(sessionId: Int) {
            abandoned += sessionId
        }
    }
}

private class MemoryDataStore : DataStore<Preferences> {
    private val current = MutableStateFlow(emptyPreferences())
    private val writes = Mutex()

    override val data = current

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
        writes.withLock { transform(current.value).also { current.value = it } }
}
