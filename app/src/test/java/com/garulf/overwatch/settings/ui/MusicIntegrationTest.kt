package com.garulf.overwatch.settings.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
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
class MusicIntegrationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val address = MutableStateFlow<String?>(null)
    private val attempts = mutableListOf<List<String>>()
    private var problem: String? = null
    private val actions = MusicActions(
        address = address,
        connect = { url, user, secret ->
            attempts += listOf(url, user, secret)
            if (problem == null) address.value = url
            problem
        },
        disconnect = { address.value = null; null },
    )

    private fun press(button: String) {
        compose.onNodeWithText(button).performClick()
        compose.waitForIdle()
    }

    private fun type(field: String, text: String) = compose.onNodeWithContentDescription(field).performTextReplacement(text)

    @Test
    fun connectsThenOffersToDisconnect() {
        compose.setContent { OverwatchTheme { Column { MusicIntegration(actions) } } }
        press(MUSIC_CONNECT)
        val hidden = SemanticsMatcher.keyIsDefined(SemanticsProperties.Password)
        compose.onNodeWithContentDescription(MUSIC_ADDRESS).assert(!hidden).assertIsFocused()
        compose.onNodeWithContentDescription(MUSIC_SECRET).assert(hidden)
        press("Connect")
        compose.onNodeWithText(MUSIC_NO_SECRET).assertExists()
        assertEquals(emptyList<List<String>>(), attempts)
        type(MUSIC_ADDRESS, "10.0.0.5")
        type(MUSIC_USER, "tv")
        type(MUSIC_SECRET, "drawn-record")
        problem = "Wrong login."
        press("Connect")
        compose.onNodeWithText("Wrong login.").assertExists()
        problem = null
        press("Connect")
        assertEquals(listOf("10.0.0.5", "tv", "drawn-record"), attempts.last())
        compose.onNodeWithText(MUSIC_CHANGE).assertExists()
        compose.onNodeWithText(MUSIC_NEEDS_NEXT).assertExists()
        press(MUSIC_DISCONNECT)
        press("Disconnect")
        assertEquals(null, address.value)
        compose.onNodeWithText(MUSIC_CONNECT).assertExists()
    }
}
