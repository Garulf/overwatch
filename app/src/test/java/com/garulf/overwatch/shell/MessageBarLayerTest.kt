package com.garulf.overwatch.shell

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.ui.LocalToastLayer
import com.garulf.overwatch.ui.ToastLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MessageBarLayerTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val layer = ToastLayer()
    private var otherBarOpen by mutableStateOf(false)
    private var message by mutableStateOf<String?>("Added")

    private fun render(bar: Modifier = Modifier) {
        compose.setContent {
            CompositionLocalProvider(LocalToastLayer provides layer) {
                Box(Modifier.fillMaxSize()) {
                    MessageBar(message, bar)
                    if (otherBarOpen) MessageBar(null, Modifier)
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun aBarWithNoMessageLeavesAnotherBarsToastUp() {
        render()
        compose.runOnIdle { otherBarOpen = true }
        compose.waitForIdle()
        assertEquals("Added", layer.message)
    }

    @Test
    fun theBarsModifierReachesTheLayer() {
        val placement = Modifier.padding(3.dp)
        render(placement)
        assertSame(placement, layer.modifier)
    }

    @Test
    fun clearingTheMessageClearsTheLayer() {
        render()
        compose.runOnIdle { message = null }
        compose.waitForIdle()
        assertNull(layer.message)
    }
}
