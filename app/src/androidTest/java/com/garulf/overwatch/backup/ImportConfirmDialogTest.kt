package com.garulf.overwatch.backup

import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.settings.ui.ImportConfirmDialog
import com.garulf.overwatch.shelf.AppOrder
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ImportConfirmDialogTest {
    @get:Rule
    val rule = createComposeRule()

    private val backup = BackupFile(
        schemaVersion = 1,
        exportedAt = "2026-01-01T00:00:00Z",
        device = "Example TV",
        launcher = LauncherSection(null, TemperatureUnit.CELSIUS, false, AppOrder.A_TO_Z),
        profiles = listOf(ProfileSection("owner", listOf(AppPrefEntry("com.example", true, false, 0)))),
    )

    private var imported = 0
    private var cancelled = 0

    private fun show() = rule.setContent {
        var open by remember { mutableStateOf(true) }
        if (open) {
            ImportConfirmDialog(
                preview = DecodeResult.Ok(backup),
                onImport = { imported++ },
                onCancel = { cancelled++; open = false },
            )
        }
    }

    @Test
    fun focusLandsOnImport() {
        show()
        rule.waitForIdle()
        rule.onNodeWithText("Import").assertIsFocused()
    }

    @Test
    fun backCancels() {
        show()
        rule.waitForIdle()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        rule.waitForIdle()
        assertEquals(1, cancelled)
        assertEquals(0, imported)
    }
}
