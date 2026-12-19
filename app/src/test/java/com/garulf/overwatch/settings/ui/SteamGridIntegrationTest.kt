package com.garulf.overwatch.settings.ui

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SteamGridIntegrationTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test
    fun fieldIsMaskedAndTheSavedKeyIsNeverPrefilled() {
        val enabled = MutableStateFlow(false)
        val saved = mutableListOf<String?>()
        val actions = GridActions(enabled = enabled) { key ->
            saved += key
            enabled.value = key != null
            null
        }
        compose.setContent { OverwatchTheme { Column { SteamGridIntegration(actions) } } }
        compose.onNodeWithText("SteamGridDB").performClick()
        val field = compose.onNode(hasSetTextAction())
        field.assert(hasAnyAncestor(hasTestTag(SETTINGS_DIALOG_TAG)))
        field.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
        field.performTextInput("test-value")
        compose.onNodeWithText("Save").performClick()
        assertEquals(listOf("test-value"), saved)
        compose.onNodeWithTag(SETTINGS_DIALOG_TAG).assertDoesNotExist()
        compose.onNodeWithText("SteamGridDB").performClick()
        assertEquals("", field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        compose.onNodeWithText("Remove SteamGridDB key").performClick()
        compose.onNodeWithText("Remove").performClick()
        assertEquals(listOf("test-value", null), saved)
    }
}
