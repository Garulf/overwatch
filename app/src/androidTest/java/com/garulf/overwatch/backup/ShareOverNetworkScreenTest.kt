package com.garulf.overwatch.backup

import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.test.platform.app.InstrumentationRegistry
import com.garulf.overwatch.settings.ui.ShareActions
import com.garulf.overwatch.settings.ui.ShareOverNetworkScreen
import java.net.ConnectException
import java.net.Socket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test

class ShareOverNetworkScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val actions = ShareActions.Unavailable.copy(lanIp = { "127.0.0.1" })

    private fun portOpen(port: Int): Boolean =
        try {
            Socket("127.0.0.1", port).close()
            true
        } catch (_: ConnectException) {
            false
        }

    @Test
    fun showsUrlAndCodeAndBackStopsTheServer() {
        var open by mutableStateOf(true)
        rule.setContent {
            if (open) ShareOverNetworkScreen(actions, includeSecrets = false, onClose = { open = false }, code = "654321")
        }
        rule.waitForIdle()
        rule.onNodeWithText("654321").assertIsDisplayed()
        rule.onNodeWithText("Waiting").assertIsDisplayed()

        val urlNode = rule.onNodeWithText("http://127.0.0.1:", substring = true)
        urlNode.assertIsDisplayed()
        val url = urlNode.fetchSemanticsNode().config
            .first { it.key.name == "Text" }.value.let { (it as List<*>).first().toString() }
        val port = Regex(":(\\d+)/").find(url)!!.groupValues[1].toInt()
        assertTrue(portOpen(port))

        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        rule.waitForIdle()
        assertEquals(false, open)
        if (portOpen(port)) fail("server still listening after Back")
    }

    @Test
    fun noNetworkSaysSo() {
        rule.setContent {
            ShareOverNetworkScreen(actions.copy(lanIp = { null }), includeSecrets = false, onClose = {})
        }
        rule.waitForIdle()
        rule.onNodeWithText("Connect the TV to your network to share.").assertIsDisplayed()
    }
}
