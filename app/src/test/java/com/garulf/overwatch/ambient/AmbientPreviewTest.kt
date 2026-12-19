package com.garulf.overwatch.ambient

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class AmbientPreviewTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun aRemotePressDismissesThePreviewOnceOnRelease() {
        val visible = mutableStateOf(true)
        var dismissals = 0
        compose.setContent {
            if (visible.value) {
                AmbientPreview(onDismiss = {
                    dismissals++
                    visible.value = false
                }) { BasicText("Preview") }
            }
        }
        compose.onNodeWithText("Preview").performKeyInput { keyDown(Key.DirectionRight) }
        compose.runOnIdle { assertEquals(0, dismissals) }
        compose.onNodeWithText("Preview").performKeyInput { keyUp(Key.DirectionRight) }
        compose.onNodeWithText("Preview").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, dismissals) }
    }
}
