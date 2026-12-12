package com.garulf.overwatch.quick

import android.app.Application
import android.view.View
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.notify.Notice
import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.notify.NoticeTarget
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shell.QuickTab
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.weather.WeatherState
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val NOW = 1_800_000_000_000L
private const val RAIL_TAG = "stand-in-rail"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NotificationsTabTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Before
    fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private fun notice(key: String, title: String, postedAt: Long = NOW - 300_000, firstSeenAt: Long? = null) = Notice(
        key = key,
        family = NoticeFamily.APPS,
        title = title,
        body = "Made-up body $key",
        packageName = null,
        postedAt = postedAt,
        firstSeenAt = firstSeenAt,
        target = NoticeTarget.OpenApp("com.example.$key"),
    )

    private val three = listOf(notice("a", "First made-up"), notice("b", "Second made-up"), notice("c", "Third made-up"))

    private fun render(notices: List<Notice>, onOpen: (Notice) -> Unit = {}, railFocus: FocusRequester = FocusRequester()) {
        compose.setContent {
            OverwatchTheme {
                Column {
                    Box(Modifier.size(10.dp).focusRequester(railFocus).testTag(RAIL_TAG).focusable())
                    NotificationsTab(notices, NOW, onOpen, onEmptied = { railFocus.requestFocus() }, zone = ZoneOffset.UTC)
                }
            }
        }
    }

    @Test
    fun emptyShowsNoNewNotifications() {
        render(emptyList())
        compose.onNodeWithText("No new notifications").assertExists()
    }

    @Test
    fun rowsShowTitleBodyAndTimestamp() {
        render(listOf(notice("a", "Made-up title")))
        compose.onNodeWithText("Made-up title").assertExists()
        compose.onNodeWithText("Made-up body a").assertExists()
        compose.onNodeWithText("5 MIN AGO").assertExists()
    }

    @Test
    fun newDotOnlyWithinTenMinutes() {
        render(
            listOf(
                notice("unseen", "Unseen"),
                notice("fresh", "Fresh", firstSeenAt = NOW - 599_999),
                notice("old", "Old", firstSeenAt = NOW - 600_000),
            ),
        )
        assertEquals(2, compose.onAllNodesWithTag(NEW_DOT_TAG, useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test
    fun okOnRowCallsOnOpen() {
        val opened = mutableListOf<String>()
        render(three, onOpen = { opened += it.key })
        compose.onNodeWithText("Second made-up").performClick()
        assertEquals(listOf("b"), opened)
    }

    @Test
    fun removingFocusedRowMovesFocusToNeighbour() {
        var notices by mutableStateOf(three)
        compose.setContent {
            OverwatchTheme { NotificationsTab(notices, NOW, onOpen = {}, zone = ZoneOffset.UTC) }
        }
        focusRow("Second made-up")

        compose.runOnIdle { notices = notices.filterNot { it.key == "b" } }

        compose.onNodeWithText("Third made-up").assertIsFocused()
    }

    @Test
    fun removingLastRowMovesFocusToTabRail() {
        var notices by mutableStateOf(listOf(notice("a", "Only made-up")))
        val rail = FocusRequester()
        compose.setContent {
            OverwatchTheme {
                Column {
                    Box(Modifier.size(10.dp).focusRequester(rail).testTag(RAIL_TAG).focusable())
                    NotificationsTab(notices, NOW, onOpen = {}, onEmptied = { rail.requestFocus() }, zone = ZoneOffset.UTC)
                }
            }
        }
        focusRow("Only made-up")

        compose.runOnIdle { notices = emptyList() }

        compose.onNodeWithTag(RAIL_TAG).assertIsFocused()
        compose.onNodeWithText("No new notifications").assertExists()
    }

    @Test
    fun openingTabMarksAllSeen() {
        var opened = 0
        var tab by mutableStateOf(QuickTab.NOTIFICATIONS)
        compose.setContent {
            OverwatchTheme {
                androidx.compose.runtime.key(tab) {
                    QuickAccessPanel(
                        initialTab = tab,
                        weather = WeatherState(null, null, TemperatureUnit.CELSIUS),
                        lowEffects = false,
                        onLowEffects = {},
                        onOpenSettings = {},
                        onLaunchSettings = {},
                        now = { NOW },
                        notices = three,
                        onNotificationsOpened = { opened++ },
                    )
                }
            }
        }
        compose.waitForIdle()
        assertEquals(1, opened)

        compose.runOnIdle { tab = QuickTab.WEATHER }
        compose.waitForIdle()
        compose.runOnIdle { tab = QuickTab.NOTIFICATIONS }
        compose.waitForIdle()
        assertEquals(2, opened)
    }

    @Test
    fun arrivalsWhileShowingAreMarkedSeen() {
        var opened = 0
        var notices by mutableStateOf(listOf(notice("a", "First made-up")))
        compose.setContent {
            OverwatchTheme { panel(notices, now = { NOW }, onOpened = { opened++ }) }
        }
        compose.waitForIdle()
        assertEquals(1, opened)

        compose.runOnIdle { notices = notices.map { it.copy(firstSeenAt = NOW) } }
        compose.waitForIdle()
        assertEquals(1, opened)

        compose.runOnIdle { notices = listOf(notice("b", "Second made-up")) + notices }
        compose.waitForIdle()
        assertEquals(2, opened)
    }

    @Test
    fun timesAndNewDotAgeWhileShowing() {
        var clock = NOW
        compose.setContent {
            OverwatchTheme { panel(listOf(notice("a", "Aging made-up", firstSeenAt = NOW - 590_000)), now = { clock }) }
        }
        compose.onNodeWithText("5 MIN AGO").assertExists()
        assertEquals(1, compose.onAllNodesWithTag(NEW_DOT_TAG, useUnmergedTree = true).fetchSemanticsNodes().size)

        clock = NOW + 60_000
        compose.mainClock.advanceTimeBy(31_000)
        compose.waitForIdle()

        compose.onNodeWithText("6 MIN AGO").assertExists()
        assertEquals(0, compose.onAllNodesWithTag(NEW_DOT_TAG, useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @androidx.compose.runtime.Composable
    private fun panel(notices: List<Notice>, now: () -> Long, onOpened: () -> Unit = {}) = QuickAccessPanel(
        initialTab = QuickTab.NOTIFICATIONS,
        weather = WeatherState(null, null, TemperatureUnit.CELSIUS),
        lowEffects = false,
        onLowEffects = {},
        onOpenSettings = {},
        onLaunchSettings = {},
        now = now,
        notices = notices,
        onNotificationsOpened = onOpened,
    )

    private fun focusRow(title: String) {
        compose.onNodeWithText(title).requestFocus()
        compose.onNodeWithText(title).assertIsFocused()
    }
}
