package com.garulf.overwatch.update.ui

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.garulf.overwatch.profile.PinCheck
import com.garulf.overwatch.settings.ui.OwnerGatePane
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.update.Asset
import com.garulf.overwatch.update.Release
import com.garulf.overwatch.update.ReleaseVersion
import com.garulf.overwatch.update.UpdateChannel
import com.garulf.overwatch.update.UpdateError
import com.garulf.overwatch.update.UpdateInterval
import com.garulf.overwatch.update.UpdatePrefs
import com.garulf.overwatch.update.UpdateState
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

private const val NOW = 1_800_000_000_000L
private const val MINUTE = 60_000L

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SystemPaneTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val state = MutableStateFlow<UpdateState>(UpdateState.UpToDate(null))
    private val prefs = MutableStateFlow(UpdatePrefs())
    private val installAccess = MutableStateFlow(true)
    private val autoRestart = MutableStateFlow(true)
    private val autoRestartSet = mutableListOf<Boolean>()
    private var errorsDismissed = 0
    private val paneShown = mutableStateOf(true)
    private var checks = 0
    private var applies = 0
    private var restarts = 0
    private var accessOpened = 0
    private val channels = mutableListOf<UpdateChannel>()

    private val release = Release(
        version = ReleaseVersion("9.9.0", null),
        title = "Overwatch 9.9.0",
        notes = "## Changes\n- Made-up fix for the made-up bug",
        publishedAt = Instant.parse("2026-12-14T12:00:00Z"),
        apk = Asset("overwatch-9.9.0.apk", "https://example.invalid/apk".toHttpUrl(), 61_300_000),
        dm = Asset("overwatch-9.9.0.dm", "https://example.invalid/dm".toHttpUrl(), 1_000),
        sums = Asset("SHA256SUMS", "https://example.invalid/sums".toHttpUrl(), 0),
    )

    private fun actions(mainUser: Boolean) = UpdateActions(
        state = state,
        prefs = prefs,
        installAccess = installAccess,
        checkNow = {
            checks++
            state.value = UpdateState.Checking
        },
        apply = { applies++ },
        applyFromPhone = {},
        restartNow = { restarts++ },
        setChannel = { channels += it },
        setInterval = { prefs.value = prefs.value.copy(interval = it) },
        setAutoInstall = {},
        setAutoRestart = { autoRestartSet += it },
        autoRestart = autoRestart,
        dismissError = {
            errorsDismissed++
            state.value = UpdateState.UpToDate(NOW)
        },
        openInstallAccess = { accessOpened++ },
        mainUser = mainUser,
    )

    private fun render(unlocked: Boolean = true, mainUser: Boolean = true) {
        compose.setContent {
            OverwatchTheme {
                Column {
                    if (paneShown.value) SystemPane(
                        updates = actions(mainUser),
                        unlocked = unlocked,
                        ownerGate = { OwnerGatePane("Owner", check = { PinCheck.Wrong }, onUnlocked = {}) },
                        clock = { NOW },
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun upToDateShowsCheckButtonAndLastChecked() {
        state.value = UpdateState.UpToDate(NOW - 5 * MINUTE)
        render()
        compose.onNodeWithText("Up to date: last checked 5 minutes ago").assertExists()
        compose.onNodeWithText("Check For Updates").performClick()
        assertEquals(1, checks)
    }

    @Test
    fun neverCheckedShowsUpToDate() {
        render()
        compose.onNodeWithText("Up to date").assertExists()
    }

    @Test
    fun afterEmptyCheckShowsDisabledUpToDateFor4s() {
        state.value = UpdateState.UpToDate(NOW - 5 * MINUTE)
        render()
        compose.onNodeWithText("Check For Updates").performClick()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        state.value = UpdateState.UpToDate(NOW)
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Up-to-date").assertIsNotEnabled()
        compose.onNodeWithText("Check For Updates").assertDoesNotExist()
        compose.mainClock.advanceTimeBy(3_800)
        compose.onNodeWithText("Up-to-date").assertExists()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("Up-to-date").assertDoesNotExist()
        compose.onNodeWithText("Check For Updates").assertExists()
    }

    @Test
    fun backgroundCheckDoesNotShowUpToDate() {
        state.value = UpdateState.Checking
        render()
        state.value = UpdateState.UpToDate(NOW)
        compose.waitForIdle()
        compose.onNodeWithText("Up-to-date").assertDoesNotExist()
        compose.onNodeWithText("Check For Updates").assertExists()
    }

    @Test
    fun checkingBeforeAnyCheckHasNoDescription() {
        state.value = UpdateState.Checking
        render()
        compose.onNodeWithText("Up to date").assertDoesNotExist()
        compose.onNodeWithText("Up to date", substring = true).assertDoesNotExist()
    }

    @Test
    fun checkingIsDisabled() {
        state.value = UpdateState.Checking
        render()
        compose.onNodeWithText("Checking").assertIsNotEnabled()
        compose.onNodeWithText("Checking").performClick()
        assertEquals(0, checks)
    }

    @Test
    fun availableShowsApplyAndNotes() {
        state.value = UpdateState.Available(release)
        render()
        compose.onNodeWithText("Overwatch 9.9.0").assertExists()
        compose.onNodeWithText("Made-up fix for the made-up bug", substring = true).assertExists()
        compose.onNodeWithText("Apply").performClick()
        assertEquals(1, applies)
    }

    @Test
    fun downloadingShowsApplyingPercentAndBytes() {
        state.value = UpdateState.Downloading(release, bytes = 42_000_000, total = 61_300_000)
        render()
        compose.onNodeWithText("Applying 68%").assertExists()
        compose.onNodeWithText("42.0 MB / 61.3 MB").assertExists()
        compose.onNodeWithText("Automatically restart when complete").assertExists()
    }

    @Test
    fun zeroPercentDownloadShowsAnEmptyBarNotTheSweep() {
        state.value = UpdateState.Downloading(release, bytes = 0, total = 61_300_000)
        render()
        compose.onNodeWithTag(APPLYING_SWEEP_TAG, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag(APPLYING_BAR_TAG, useUnmergedTree = true).assertExists()
    }

    @Test
    fun installingShowsTheSweep() {
        state.value = UpdateState.Installing(release)
        render()
        compose.onNodeWithTag(APPLYING_SWEEP_TAG, useUnmergedTree = true).assertExists()
    }

    @Test
    fun autoRestartToggleShowsTheRepositoryValue() {
        state.value = UpdateState.Downloading(release, bytes = 42_000_000, total = 61_300_000)
        render()
        compose.onNodeWithText("Automatically restart when complete").performClick()
        assertEquals(listOf(false), autoRestartSet)

        autoRestart.value = false
        reenter()
        compose.onNodeWithText("Automatically restart when complete").performClick()
        assertEquals(listOf(false, true), autoRestartSet)
    }

    @Test
    fun restartSaysOverwatchWillReopenWithOverlayAccess() {
        ShadowSettings.setCanDrawOverlays(true)
        state.value = UpdateState.Ready(release)
        render()
        compose.onNodeWithText("Overwatch will reopen").assertExists()
        state.value = UpdateState.RestartRequired(release)
        compose.waitForIdle()
        compose.onNodeWithText("Overwatch will reopen").assertExists()
    }

    @Test
    fun restartSaysNothingWithoutOverlayAccess() {
        ShadowSettings.setCanDrawOverlays(false)
        state.value = UpdateState.Ready(release)
        render()
        compose.onNodeWithText("Restart").assertExists()
        compose.onNodeWithText("Overwatch will reopen").assertDoesNotExist()
    }

    @Test
    fun dismissedErrorStaysDismissedAfterLeaving() {
        state.value = UpdateState.Failed(UpdateError.INSTALL, release)
        render()
        compose.onNodeWithText("Dismiss").performClick()
        compose.waitForIdle()
        assertEquals(1, errorsDismissed)

        reenter()
        compose.onNodeWithText("Update Error").assertDoesNotExist()
    }

    private fun reenter() {
        paneShown.value = false
        compose.waitForIdle()
        paneShown.value = true
        compose.waitForIdle()
    }

    @Test
    fun readyShowsRestart() {
        state.value = UpdateState.Ready(release)
        render()
        compose.onNodeWithText("Restart").performClick()
        assertEquals(1, restarts)
        state.value = UpdateState.RestartRequired(release)
        compose.waitForIdle()
        compose.onNodeWithText("Restart").performClick()
        assertEquals(2, restarts)
    }

    @Test
    fun failedOpensUpdateErrorDialog() {
        state.value = UpdateState.Failed(UpdateError.INSTALL, release)
        render()
        compose.onNodeWithText("Update Error").assertExists()
        compose.onNodeWithText("An error was encountered during the update process, please try again.").assertExists()
        compose.onNodeWithText("Dismiss").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Update Error").assertDoesNotExist()
        compose.onNodeWithText("Check For Updates").assertExists()
    }

    @Test
    fun downloadFailureNamesTheNetwork() {
        state.value = UpdateState.Failed(UpdateError.NETWORK, null)
        render()
        compose.onNodeWithText("Please check your network connection", substring = true).assertExists()
    }

    @Test
    fun channelRowsNeedOwnerWhenLocked() {
        render(unlocked = false)
        compose.onNodeWithText("Software Updates").assertExists()
        compose.onNodeWithText("Ask the owner to unlock").assertExists()
        compose.onNodeWithText("Update Channel").assertDoesNotExist()
        compose.onNodeWithText("Update check interval").assertDoesNotExist()
        compose.onNodeWithText("Install updates automatically").assertDoesNotExist()
    }

    @Test
    fun channelPickerShowsDescriptions() {
        render()
        compose.onNodeWithText("Update Channel").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Recommended experience for most users.").assertExists()
        compose.onNodeWithText("Beta").performClick()
        compose.waitForIdle()
        assertEquals(listOf(UpdateChannel.BETA), channels)
    }

    @Test
    fun intervalPickerUpdatesTheScheduleEvenWithAutoInstallOff() {
        prefs.value = UpdatePrefs(autoInstall = false)
        render()
        compose.onNodeWithText("15 minutes").assertExists()
        compose.onNodeWithText("Update check interval").performClick()
        compose.onNodeWithText("30 minutes").performClick()
        compose.waitForIdle()
        assertEquals(UpdatePrefs(autoInstall = false, interval = UpdateInterval.MINUTES_30), prefs.value)
        compose.onNodeWithText("30 minutes").assertExists()
        assertEquals(0, checks)
    }

    @Test
    fun leaveBetaShownOnlyOnBeta() {
        render()
        compose.onNodeWithText("Leave Beta").assertDoesNotExist()
        prefs.value = UpdatePrefs(channel = UpdateChannel.BETA)
        compose.waitForIdle()
        compose.onNodeWithText("Return to Stable Channel").assertExists()
        compose.onNodeWithText("Leave Beta").performClick()
        assertEquals(listOf(UpdateChannel.STABLE), channels)
    }

    @Test
    fun noInstallAccessExplains() {
        installAccess.value = false
        render()
        compose.onNodeWithText("Updates will ask before installing", substring = true).performClick()
        assertEquals(1, accessOpened)
        installAccess.value = true
        compose.waitForIdle()
        compose.onNodeWithText("Updates will ask before installing", substring = true).assertDoesNotExist()
    }

    @Test
    fun secondaryUserShowsManagedNote() {
        render(mainUser = false)
        compose.onNodeWithText("Updates are managed from the owner's profile").assertExists()
        compose.onNodeWithText("Check For Updates").assertDoesNotExist()
        compose.onNodeWithText("Update Channel").assertDoesNotExist()
        compose.onNodeWithText("Update check interval").assertDoesNotExist()
        compose.onNodeWithText("Ask the owner to unlock").assertDoesNotExist()
    }

    @Test
    fun lastCheckedReadsInPlainWords() {
        assertEquals("just now", checkedAgo(30_000))
        assertEquals("1 minute ago", checkedAgo(MINUTE))
        assertEquals("5 minutes ago", checkedAgo(5 * MINUTE))
        assertEquals("2 hours ago", checkedAgo(125 * MINUTE))
        assertEquals("1 day ago", checkedAgo(24 * 60 * MINUTE))
        assertEquals("3 days ago", checkedAgo(3 * 24 * 60 * MINUTE))
    }

    @Test
    fun notesBecomePlainText() {
        assertEquals("Changes\n• First\n• Second", plainNotes("## Changes\r\n- First\n* Second"))
    }
}
