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
class HomeAssistantIntegrationTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test
    fun setupWorksWithoutStatusBarAndNeverPrefillsTheToken() {
        val server = "https://ha.example"
        val address = MutableStateFlow<String?>(null)
        var token: String? = null
        val actions = HomeAssistantActions(
            address = address,
            connect = { url, value ->
                address.value = url
                token = value
                null
            },
            disconnect = {
                address.value = null
                token = null
                null
            },
        )
        compose.setContent { OverwatchTheme { Column { HomeAssistantIntegration(actions) } } }
        compose.onNodeWithText("Connect Home Assistant").performClick()
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput(server)
        compose.onNodeWithText("Next").performClick()
        field.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
        field.performTextInput("test-value")
        compose.onNodeWithText("Connect").performClick()
        compose.onNodeWithText("Change Home Assistant connection").performClick()
        assertEquals(server, address.value)
        assertEquals("test-value", token)
        assertEquals(server, field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        compose.onNodeWithText("Next").performClick()
        assertEquals("", field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        field.assert(hasAnyAncestor(hasTestTag(SETTINGS_DIALOG_TAG)))
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Disconnect Home Assistant").performClick()
        compose.onNodeWithText("Disconnect").performClick()
        compose.onNodeWithText("Connect Home Assistant").assertExists()
        assertEquals(null, token)
    }
}
