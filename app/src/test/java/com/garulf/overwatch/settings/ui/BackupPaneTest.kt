package com.garulf.overwatch.settings.ui

import android.app.Application
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.garulf.overwatch.backup.BackupEntry
import com.garulf.overwatch.backup.BackupFile
import com.garulf.overwatch.backup.DecodeResult
import com.garulf.overwatch.backup.ImportResult
import com.garulf.overwatch.backup.LauncherSection
import com.garulf.overwatch.backup.RestoreCategory
import com.garulf.overwatch.backup.RestoreRequest
import com.garulf.overwatch.backup.RestoreSelection
import com.garulf.overwatch.backup.restoreOptions
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class BackupPaneTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val saved = BackupEntry("overwatch-2026-12-10.json", 1_000L, 2_000L)
    private val beforeImport = BackupEntry("overwatch-before-import-20261210-1946.json", 2_000L, 2_000L)
    private var files = listOf(saved)
    private var lists = 0

    private val backup = BackupFile(
        2, "2026-01-01T00:00:00Z", "Den",
        LauncherSection(null, TemperatureUnit.CELSIUS, false, AppOrder.A_TO_Z),
        emptyList(),
    )

    private var imported: RestoreRequest? = null

    private fun render(preview: DecodeResult.Ok = DecodeResult.Ok(backup)) {
        val actions = BackupActions.Unavailable.copy(
            folderPath = "/backups",
            export = {
                files = files + BackupEntry("overwatch-export.json", 3_000L, 2_000L)
                "overwatch-export.json"
            },
            list = {
                lists++
                files
            },
            preview = { preview },
            import = {
                imported = it
                files = files + beforeImport
                ImportResult.Applied(beforeImport.name)
            },
        )
        compose.setContent { OverwatchTheme { androidx.compose.foundation.layout.Column { BackupPane(actions) } } }
        compose.waitForIdle()
    }

    private fun waitForText(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().size == 1 }

    @Test
    fun fileListRefreshesAfterAnImport() {
        render()
        compose.onNodeWithText("Import from file").performClick()
        waitForText(saved.name)
        compose.onNodeWithText(saved.name).performClick()
        waitForText("Import")
        compose.onNodeWithText("Import").performClick()
        waitForText(beforeImport.name)
        assertEquals(2, lists)
        assertEquals(RestoreSelection.Full, imported?.selection)
    }

    @Test
    fun categoriesAreReviewedBeforeImportingThePreviewedFile() {
        render()
        compose.onNodeWithText("Import from file").performClick()
        waitForText(saved.name)
        compose.onNodeWithText(saved.name).performClick()
        waitForText("Choose categories")
        compose.onNodeWithText("Choose categories").performClick()
        waitForText("This backup has no remote bindings.")
        compose.onNodeWithText("Appearance and display").performClick()
        compose.onNodeWithText("Home and apps").performClick()
        compose.onNodeWithText("Review (2)").performClick()
        waitForText("Appearance and display, Home and apps")
        assertEquals(null, imported)
        compose.onNodeWithText("Import").performClick()
        waitForText(beforeImport.name)
        assertEquals(backup, imported?.preview?.backup)
        assertEquals(RestoreSelection.Only(setOf(RestoreCategory.APPEARANCE, RestoreCategory.HOME)), imported?.selection)
    }

    @Test
    fun separateUsersSeeTheReasonAndMustSelectAnAvailableCategory() {
        val options = backup.restoreOptions(profileImportAllowed = false)
        render(DecodeResult.Ok(backup, options))
        compose.onNodeWithText("Import from file").performClick()
        waitForText(saved.name)
        compose.onNodeWithText(saved.name).performClick()
        waitForText(requireNotNull(options.fullUnavailable))
        compose.onNodeWithText("Full import").assertDoesNotExist()
        compose.onNodeWithText("Import").assertDoesNotExist()
        compose.onNodeWithText("Integrations").performClick()
        compose.onNodeWithText("Review (1)").performClick()
        waitForText("Import only")
        compose.onNodeWithText("Import").performClick()
        waitForText(beforeImport.name)
        assertEquals(RestoreSelection.Only(setOf(RestoreCategory.INTEGRATIONS)), imported?.selection)
    }

    @Test
    fun fullyRestrictedPreviewExplainsWhyAndOffersOnlyClose() {
        val options = backup.restoreOptions(profileImportAllowed = false, mainUserLock = true)
        render(DecodeResult.Ok(backup, options))
        compose.onNodeWithText("Import from file").performClick()
        waitForText(saved.name)
        compose.onNodeWithText(saved.name).performClick()
        waitForText(requireNotNull(options.fullUnavailable))
        compose.onNodeWithText("Import").assertDoesNotExist()
        compose.onNodeWithText("Full import").assertDoesNotExist()
        compose.onNodeWithText("Close").performClick()
        assertEquals(null, imported)
    }

    @Test
    fun fileListRefreshesAfterAnExport() {
        render()
        compose.onNodeWithText("Import from file").performClick()
        waitForText(saved.name)
        compose.onNodeWithText("Export to file").performClick()
        waitForText("overwatch-export.json")
    }
}
