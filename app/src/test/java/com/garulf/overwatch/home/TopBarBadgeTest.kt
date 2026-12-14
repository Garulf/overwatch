package com.garulf.overwatch.home

import android.app.Application
import android.view.View
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.weather.WeatherState
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class TopBarBadgeTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val bellFocus = FocusRequester()

    @Before
    fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private fun render(
        badgeCount: Int,
        remote: RemoteStatus? = null,
        updatePending: Boolean = false,
        onUpdate: () -> Unit = {},
        onRemote: () -> Unit = {},
    ) = compose.setContent {
        TopBar(
            weather = WeatherState(null, null, TemperatureUnit.CELSIUS),
            network = NetworkKind.WIFI,
            now = Instant.EPOCH,
            searchFocus = FocusRequester(),
            notificationsFocus = bellFocus,
            weatherFocus = FocusRequester(),
            downFocus = FocusRequester(),
            onOpenMenu = {},
            onSearch = {},
            onNotifications = {},
            onWeather = {},
            profile = null,
            onProfiles = {},
            badgeCount = badgeCount,
            remote = remote,
            onRemote = onRemote,
            updatePending = updatePending,
            onUpdate = onUpdate,
        )
    }

    @Test
    fun remoteShortcutIsBetweenSearchAndBell() {
        var opens = 0
        render(0, RemoteStatus(true, 95)) { opens++ }
        compose.runOnIdle { bellFocus.requestFocus() }
        compose.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        compose.onNodeWithContentDescription("Remote connected, battery 95%").assertIsFocused()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.runOnIdle { assertEquals(1, opens) }
        compose.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        compose.onNodeWithContentDescription("Search").assertIsFocused()
    }

    @Test
    fun describesReportedRemoteBattery() {
        render(0, RemoteStatus(true, 78))
        compose.onNodeWithContentDescription("Remote connected, battery 78%").assertExists()
    }

    @Test
    fun missingReadingShowsConnectionOnly() {
        render(0, RemoteStatus(true))
        compose.onNodeWithContentDescription("Remote connected").assertExists()
    }

    @Test
    fun disconnectedRemoteIsDistinctFromAnUnknownBattery() {
        render(0, RemoteStatus(false))
        compose.onNodeWithContentDescription("Remote disconnected").assertExists()
    }

    @Test
    fun badgeHiddenAtZero() {
        render(0)
        compose.onNodeWithTag(BELL_BADGE_TAG).assertDoesNotExist()
        compose.onNodeWithContentDescription("Notifications").assertExists()
    }

    @Test
    fun badgeShowsCount() {
        render(3)
        compose.onNodeWithTag(BELL_BADGE_TAG, useUnmergedTree = true).assertExists()
        compose.onNodeWithText("3", useUnmergedTree = true).assertExists()
    }

    @Test
    fun bellDescriptionIncludesTheCount() {
        render(3)
        compose.onNodeWithContentDescription("Notifications, 3 new").assertExists()
    }

    @Test
    fun badgeShowsNinePlusAboveNine() {
        render(10)
        compose.onNodeWithText("9+", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("10", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun bellAlwaysFocusable() {
        render(0)
        val bell = compose.onNodeWithContentDescription("Notifications")
        bell.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Focused))
        compose.runOnIdle { bellFocus.requestFocus() }
        bell.assertIsFocused()
    }

    @Test
    fun badgeOnlyWhenPending() {
        render(0)
        compose.onNodeWithContentDescription("Update Available").assertDoesNotExist()
    }

    @Test
    fun badgeOpensSystemSettings() {
        var opens = 0
        render(0, updatePending = true, onUpdate = { opens++ })
        compose.runOnIdle { bellFocus.requestFocus() }
        compose.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        compose.onNodeWithContentDescription("Update Available").assertIsFocused()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.runOnIdle { assertEquals(1, opens) }
    }
}
