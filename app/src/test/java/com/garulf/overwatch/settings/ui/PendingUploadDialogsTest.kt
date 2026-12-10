package com.garulf.overwatch.settings.ui

import android.app.Application
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.garulf.overwatch.backup.DecodeResult
import com.garulf.overwatch.backup.share.ShareSession
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.youtube.parseChannelList
import java.net.HttpURLConnection
import java.net.URL
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PendingUploadDialogsTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val session = ShareSession("424242", "127.0.0.1", { "{}" }, { "backup.json" })
    private val actions = ShareActions.Unavailable.copy(
        preview = { DecodeResult.Invalid("not a backup") },
        parseChannels = { parseChannelList(it) },
    )

    @Before
    fun start() {
        check(session.start())
        compose.setContent { OverwatchTheme { PendingUploadDialogs(session, actions) } }
    }

    @After
    fun stop() = session.stop()

    private fun post(path: String, body: String) {
        val url = session.url!!.trimEnd('/') + path
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("X-Overwatch-Code", "424242")
        connection.outputStream.use { it.write(body.toByteArray()) }
        check(connection.responseCode in 200..299)
        connection.disconnect()
    }

    private fun waitForText(text: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun pendingBackupUploadHoldsBackTheChannelDialog() {
        post("/channels", "UC0000000000000000000001")
        waitForText("Add 1 YouTube channel to this TV?")
        post("/backup", "{}")
        waitForText("This file isn't an Overwatch backup.")
        compose.onNodeWithText("Add 1 YouTube channel to this TV?").assertDoesNotExist()
    }

    @Test
    fun channelDialogShowsOnceTheBackupIsAnswered() {
        post("/channels", "UC0000000000000000000001")
        waitForText("Add 1 YouTube channel to this TV?")
        post("/backup", "{}")
        waitForText("This file isn't an Overwatch backup.")
        session.clearUpload()
        waitForText("Add 1 YouTube channel to this TV?")
    }
}
