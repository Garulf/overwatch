package com.garulf.overwatch.settings.ui

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.web.PhoneAccessAddress
import com.garulf.overwatch.web.pairing.PhonePairings
import com.garulf.overwatch.web.pairing.RedeemResult
import java.io.File
import java.security.SecureRandom
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val ANDROID_UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) Chrome/120"
private const val HINT = "Open this address on your phone, or scan the code."
private const val NO_ADDRESS = "Connect the TV to your home network to use Phone access."

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PhoneAccessPaneTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val now = 1_765_540_800_000L
    private val pairings by lazy {
        PhonePairings(
            PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(folder.root, "phone_access.preferences_pb") }),
            SecureRandom(),
            { now },
        )
    }
    private val runRule = mutableListOf<Boolean>()
    private var shown by mutableStateOf(true)

    @After
    fun tearDown() = scope.cancel()

    private fun pairPhone() {
        val result = runBlocking { pairings.redeem(pairings.offer().code, ANDROID_UA) }
        assertTrue(result is RedeemResult.Paired)
    }

    private fun render(address: PhoneAccessAddress?) {
        compose.setContent {
            OverwatchTheme {
                Column {
                    if (shown) PhoneAccessPane(pairings, address, applyRunRule = { runRule += it }, clock = { now }, zone = ZoneOffset.UTC)
                }
            }
        }
        compose.waitForIdle()
    }

    private fun waitForText(text: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitForNoText(text: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun showsCodeAndAddress() {
        render(PhoneAccessAddress("192.168.1.40", 8754))
        waitForText("http://192.168.1.40:8754")
        val code = pairings.currentOffer.value!!.code
        compose.onNodeWithText(HINT).assertExists()
        compose.onNodeWithText(code).assertExists()
        compose.onNodeWithText("Expires in 5:00").assertExists()
        compose.onNodeWithContentDescription("QR code for http://192.168.1.40:8754/pair#$code").assertExists()
        assertEquals(listOf(true), runRule)
    }

    @Test
    fun forgetRemovesPhone() {
        pairPhone()
        render(PhoneAccessAddress("192.168.1.40", 8754))
        waitForText("Android phone")
        compose.onNodeWithText("Paired Dec 12, 2025 · Last used just now").assertExists()
        compose.onNode(hasText("Android phone") and hasClickAction()).performClick()
        waitForNoText("Android phone")
        assertEquals(emptyList<Any>(), runBlocking { pairings.phones.first() })
        assertEquals(listOf(true, true), runRule)
    }

    @Test
    fun toggleOffCallsSetEnabled() {
        render(PhoneAccessAddress("192.168.1.40", 8754))
        waitForText(HINT)
        compose.onNode(hasText("Phone access") and hasClickAction()).performClick()
        compose.waitUntil(5_000) { !runBlocking { pairings.enabled.first() } }
        waitForNoText(HINT)
        compose.waitUntil(5_000) { runRule.size == 2 }
        assertEquals(listOf(true, true), runRule)
    }

    @Test
    fun noAddressShowsHint() {
        render(null)
        waitForText(NO_ADDRESS)
        compose.onNodeWithText(HINT).assertDoesNotExist()
    }

    @Test
    fun closingClearsTheCode() {
        render(PhoneAccessAddress("192.168.1.40", 8754))
        waitForText(HINT)
        shown = false
        compose.waitForIdle()
        assertEquals(null, pairings.currentOffer.value)
        assertEquals(listOf(true, false), runRule)
    }
}
