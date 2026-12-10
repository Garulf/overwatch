package com.garulf.overwatch.settings.ui

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.youtube.parseChannelList
import com.garulf.overwatch.youtube.AddResult
import java.net.HttpURLConnection
import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ShareResultTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun waitForText(text: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun shownUrl(): String {
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("http://127.0.0.1:", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        val node = compose.onAllNodesWithText("http://127.0.0.1:", substring = true).fetchSemanticsNodes().first()
        return node.config.getOrNull(SemanticsProperties.Text)!!.first().text
    }

    @Test
    fun addResultStaysVisibleInsideTheShareScreen() {
        val actions = ShareActions.Unavailable.copy(
            lanIp = { "127.0.0.1" },
            addChannels = { AddResult(1, 1, 1) },
            parseChannels = { parseChannelList(it) },
        )
        compose.setContent { OverwatchTheme { ShareOverNetworkScreen(actions, includeSecrets = false, onClose = {}, code = "424242") } }
        val url = shownUrl()
        val connection = URL(url.trimEnd('/') + "/channels").openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("X-Overwatch-Code", "424242")
        connection.outputStream.use { it.write("UC0000000000000000000001".toByteArray()) }
        check(connection.responseCode in 200..299)
        connection.disconnect()
        waitForText("Add 1 YouTube channel to this TV?")
        compose.onNode(hasText("Add")).performClick()
        waitForText("Added 1 channel. 1 already added. 1 left out (200-channel limit).")
    }

    @Test
    fun advertisesTheResolvedIdentityOnceItIsKnown() {
        val advertised = java.util.concurrent.CopyOnWriteArrayList<Triple<String, Int, String>>()
        val advertiser = object : com.garulf.overwatch.backup.share.ShareAdvertiser {
            override fun advertise(name: String, port: Int, deviceId: String) {
                advertised += Triple(name, port, deviceId)
            }
            override fun stop() = Unit
        }
        val actions = ShareActions.Unavailable.copy(
            lanIp = { "127.0.0.1" },
            advertiser = advertiser,
            identity = { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ShareIdentity("Overwatch Test TV", "0123456789abcdef") } },
        )
        compose.setContent { OverwatchTheme { ShareOverNetworkScreen(actions, includeSecrets = false, onClose = {}, code = "424242") } }
        shownUrl()
        assertEquals(listOf("Overwatch Test TV", "0123456789abcdef"), advertised.single().let { listOf(it.first, it.third) })
    }
}
