package com.garulf.overwatch.settings.ui

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.garulf.overwatch.backup.BackupFile
import com.garulf.overwatch.backup.CopyResult
import com.garulf.overwatch.backup.LauncherSection
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shelf.AppOrder
import kotlinx.coroutines.CompletableDeferred
import androidx.compose.ui.test.assertCountEquals
import com.garulf.overwatch.backup.DecodeResult
import com.garulf.overwatch.backup.ImportResult
import com.garulf.overwatch.backup.share.FoundTv
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class CopyFromTvPanelTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val den = FoundTv("Overwatch Den", "Den", "192.168.0.20", 8080, "1111111111111111")
    private val downloads = mutableListOf<Pair<String, String>>()
    private var result: CopyResult = CopyResult.WrongCode
    private var decoded: DecodeResult = DecodeResult.Invalid("unused")

    private val imported = mutableListOf<DecodeResult>()
    private val messages = mutableListOf<String>()

    private fun actions(
        found: Flow<List<FoundTv>>,
        download: suspend (FoundTv, String) -> CopyResult = { tv, code ->
            downloads += tv.serviceName to code
            result
        },
    ) = CopyFromTvActions(
        findTvs = { found },
        download = { tv, code -> download(tv, code) },
        preview = { decoded },
        import = { request ->
            imported += request.preview
            ImportResult.Applied("undo.json")
        },
        showMessage = { messages += it },
    )

    private fun render(actions: CopyFromTvActions) {
        compose.setContent {
            OverwatchTheme { Column { CopyFromTvPanel(actions, onClose = {}, searchMs = 300) } }
        }
        compose.waitForIdle()
    }

    private fun waitForText(text: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun enterCode(code: String) {
        waitForText("Den")
        compose.onNodeWithText("Den").performClick()
        waitForText("Code shown on Den")
        compose.onNode(hasSetTextAction()).performTextInput(code)
        compose.onNode(hasText("Save")).performClick()
    }

    @Test
    fun noTvsMessageAfterTimeout() {
        render(actions(kotlinx.coroutines.flow.flow { kotlinx.coroutines.awaitCancellation() }))
        waitForText("Looking for TVs...")
        waitForText("No other TVs found. Open Share over network on the other TV and try again.")
        compose.onNodeWithText("Try again").assertExists()
    }

    @Test
    fun badCodeMessage() {
        render(actions(flowOf(listOf(den))))
        enterCode("12")
        waitForText("The code is 6 digits.")
        assertEquals(emptyList<Pair<String, String>>(), downloads)
    }

    @Test
    fun wrongCodeMessage() {
        render(actions(flowOf(listOf(den))))
        enterCode("123456")
        waitForText("Wrong code.")
        assertEquals(listOf("Overwatch Den" to "123456"), downloads)
    }

    @Test
    fun okShowsImportConfirm() {
        result = CopyResult.Ok("{}")
        decoded = DecodeResult.Invalid("not a backup")
        render(actions(flowOf(listOf(den))))
        enterCode("123456")
        waitForText(INVALID_MESSAGE)
    }

    @Test
    fun importAppliesThePreviewedBackup() {
        val backup = BackupFile(
            2, "2026-01-01T00:00:00Z", "Den",
            LauncherSection(null, TemperatureUnit.CELSIUS, false, AppOrder.A_TO_Z),
            emptyList(),
        )
        result = CopyResult.Ok("{}")
        decoded = DecodeResult.Ok(backup)
        render(actions(flowOf(listOf(den))))
        enterCode("123456")
        waitForText("Import")
        compose.onNodeWithText("Import").performClick()
        compose.waitUntil(5_000) { messages.isNotEmpty() }
        assertEquals(listOf<DecodeResult>(DecodeResult.Ok(backup)), imported)
        assertEquals(listOf("Imported. Undo with undo.json"), messages)
    }

    @Test
    fun backingOutDuringADownloadDropsItsResult() {
        val gate = CompletableDeferred<CopyResult>()
        decoded = DecodeResult.Invalid("not a backup")
        render(actions(flowOf(listOf(den)), download = { _, _ -> gate.await() }))
        enterCode("123456")
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        waitForText("Den")
        gate.complete(CopyResult.Ok("{}"))
        compose.waitForIdle()
        compose.onAllNodesWithText(INVALID_MESSAGE).assertCountEquals(0)
        compose.onNodeWithText("Den").assertExists()
    }
}
