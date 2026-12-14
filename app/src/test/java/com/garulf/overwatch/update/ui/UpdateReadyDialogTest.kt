package com.garulf.overwatch.update.ui

import android.app.Application
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.garulf.overwatch.settings.ui.SETTINGS_DIALOG_TAG
import com.garulf.overwatch.ui.modal.LocalModalTracker
import com.garulf.overwatch.ui.modal.ModalTracker
import com.garulf.overwatch.ui.modal.RegisterModal
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.update.Asset
import com.garulf.overwatch.update.Release
import com.garulf.overwatch.update.ReleaseVersion
import java.time.Instant
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class UpdateReadyDialogTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val release = Release(
        version = ReleaseVersion("0.23.0", null),
        title = "Overwatch 0.23.0",
        notes = "",
        publishedAt = Instant.parse("2026-12-14T12:00:00Z"),
        apk = Asset("overwatch-0.23.0.apk", "https://example.invalid/apk".toHttpUrl(), 1_000),
        dm = Asset("overwatch-0.23.0.dm", "https://example.invalid/dm".toHttpUrl(), 1_000),
        sums = Asset("SHA256SUMS", "https://example.invalid/sums".toHttpUrl(), 0),
    )
    private var restarts = 0
    private var declines = 0

    @Before
    fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private fun render(
        asking: Release? = release,
        overlayOpen: Boolean = false,
        tracker: ModalTracker = ModalTracker(),
        otherModal: () -> Boolean = { false },
    ) = compose.setContent {
        OverwatchTheme {
            CompositionLocalProvider(LocalModalTracker provides tracker) {
                if (otherModal()) RegisterModal()
                UpdateReadyPrompt(
                    release = asking,
                    overlayOpen = overlayOpen,
                    onRestartNow = { restarts++ },
                    onLater = { declines++ },
                )
            }
        }
    }

    private fun dialogButton(label: String) =
        compose.onNode(hasText(label) and hasClickAction() and hasAnyAncestor(hasTestTag(SETTINGS_DIALOG_TAG)))

    @Test
    fun dialogCopy() {
        render()
        compose.onNodeWithText("Update Ready").assertExists()
        compose.onNodeWithText("Overwatch 0.23.0 is ready to install. Overwatch will restart.").assertExists()
        dialogButton("Later").assertExists()
        compose.waitForIdle()
        dialogButton("Restart Now").assertIsFocused()
    }

    @Test
    fun restartNowCallsRestart() {
        render()
        dialogButton("Restart Now").performClick()
        compose.runOnIdle {
            assertEquals(1, restarts)
            assertEquals(0, declines)
        }
    }

    @Test
    fun laterAndBackDecline() {
        render()
        dialogButton("Later").performClick()
        compose.runOnIdle { assertEquals(1, declines) }
        compose.waitForIdle()
        compose.runOnUiThread { ShadowDialog.getLatestDialog().onBackPressed() }
        compose.runOnIdle {
            assertEquals(2, declines)
            assertEquals(0, restarts)
        }
    }

    @Test
    fun dialogWaitsForOpenModal() {
        val pinOpen = mutableStateOf(true)
        render(otherModal = { pinOpen.value })
        compose.onNodeWithTag(SETTINGS_DIALOG_TAG).assertDoesNotExist()
        compose.runOnIdle { pinOpen.value = false }
        compose.onNodeWithText("Update Ready").assertExists()
    }

    @Test
    fun dialogWaitsForShellOverlay() {
        render(overlayOpen = true)
        compose.onNodeWithTag(SETTINGS_DIALOG_TAG).assertDoesNotExist()
    }

    @Test
    fun noDialogWithoutAReadyUpdate() {
        render(asking = null)
        compose.onNodeWithTag(SETTINGS_DIALOG_TAG).assertDoesNotExist()
    }
}
