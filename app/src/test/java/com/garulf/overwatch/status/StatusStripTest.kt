package com.garulf.overwatch.status

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.garulf.overwatch.home.NetworkKind
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import com.garulf.overwatch.home.RemoteStatus
import com.garulf.overwatch.profile.OWNER_SEED
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class StatusStripTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test fun longMusicLabelsLeaveRoomForIndicatorsAndDisappearWhenHidden() {
        val door = Indicator("door", "Back door", "mdi:lock", -1, "locked")
        val all = VisibleItems.everything(listOf(door))
        val visible = mutableStateOf(all)
        val title = "Long song ".repeat(10) + " · Artist"
        compose.setContent {
            OverwatchTheme {
                StatusStrip(StatusSettings(enabled = true), listOf(door), visible.value, SystemReadings(NetworkKind.WIFI, track = title))
            }
        }
        val bounds = compose.onNodeWithText(title).fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.width > 0f)
        assertTrue(compose.onNodeWithContentDescription("Back door").fetchSemanticsNode().boundsInRoot.right <= bounds.left)
        assertTrue(bounds.right <= compose.onNodeWithContentDescription("Search").fetchSemanticsNode().boundsInRoot.left)
        compose.runOnIdle { visible.value = all.copy(system = all.system - SystemItem.MUSIC) }
        compose.onNodeWithText(title).assertDoesNotExist()
    }

    @Test fun singleChangeReservesOtherIconAndTitlePositions() {
        val door = Indicator("door", "Back door", "mdi:lock", -1, "locked")
        val alarm = Indicator("alarm", "Alarm", "mdi:shield", -1, "off")
        val all = VisibleItems(setOf("door", "alarm"), SystemItem.entries.toSet())
        val visible = mutableStateOf(all)
        val count = mutableStateOf(2)
        compose.setContent {
            OverwatchTheme {
                StatusStrip(StatusSettings(enabled = true), listOf(door, alarm), visible.value, SystemReadings(NetworkKind.WIFI, unread = count.value))
            }
        }
        fun doorBounds() = compose.onNodeWithContentDescription("Back door").fetchSemanticsNode().boundsInRoot
        val initial = doorBounds()
        compose.onNodeWithText("Alarm").assertExists()
        compose.runOnIdle {
            visible.value = VisibleItems(setOf("door"))
            count.value = 25
        }
        compose.waitForIdle()
        assertEquals(initial, doorBounds())
        compose.onNodeWithText("Alarm").assertDoesNotExist()
        compose.runOnIdle { visible.value = all }
        compose.onNodeWithText("9+").assertExists()
        assertEquals(initial, doorBounds())
    }

    @Test fun showsSearchRemoteAndProfileInTopBarOrder() {
        val readings = SystemReadings(
            NetworkKind.WIFI,
            remote = RemoteStatus(connected = true, batteryPercent = 80),
            profile = OWNER_SEED.copy(name = "Zed"),
        )
        compose.setContent {
            OverwatchTheme {
                StatusStrip(StatusSettings(enabled = true), emptyList(), VisibleItems(system = SystemItem.entries.toSet()), readings)
            }
        }
        fun left(node: androidx.compose.ui.test.SemanticsNodeInteraction) = node.fetchSemanticsNode().boundsInRoot.left
        val search = left(compose.onNodeWithContentDescription("Search"))
        val remote = left(compose.onNodeWithContentDescription("Remote connected, battery 80%"))
        val bell = left(compose.onNodeWithContentDescription("Notifications"))
        val avatar = left(compose.onNodeWithText("Z"))
        assertTrue(search < remote)
        assertTrue(remote < bell)
        assertTrue(bell < avatar)
    }

    @Test fun neverShownItemsLeaveNoGap() {
        val readings = SystemReadings(NetworkKind.WIFI, profile = OWNER_SEED)
        val settings = mutableStateOf(StatusSettings(enabled = true))
        compose.setContent {
            OverwatchTheme {
                StatusStrip(settings.value, emptyList(), VisibleItems(system = SystemItem.entries.toSet() - SystemItem.PROFILE), readings)
            }
        }
        fun bellRight() = compose.onNodeWithContentDescription("Notifications").fetchSemanticsNode().boundsInRoot.right
        val reserved = bellRight()
        compose.runOnIdle { settings.value = StatusSettings(enabled = true, visibility = mapOf(SystemItem.PROFILE to Visibility.NEVER)) }
        compose.waitForIdle()
        assertTrue(bellRight() > reserved)
    }

    @Test fun syncSpinnerAppearsOnlyDuringSyncAndLeavesSearchInPlace() {
        val readings = mutableStateOf(SystemReadings(NetworkKind.WIFI))
        val settings = mutableStateOf(StatusSettings(enabled = true))
        compose.setContent {
            OverwatchTheme {
                StatusStrip(settings.value, emptyList(), VisibleItems.everything(emptyList()), readings.value)
            }
        }
        val spinner = compose.onNodeWithContentDescription("Syncing changes")
        fun searchLeft() = compose.onNodeWithContentDescription("Search").fetchSemanticsNode().boundsInRoot.left
        val initial = searchLeft()
        spinner.assertDoesNotExist()
        compose.runOnIdle { readings.value = readings.value.copy(syncing = true) }
        spinner.assertExists()
        assertEquals(initial, searchLeft())
        compose.runOnIdle { settings.value = settings.value.copy(visibility = mapOf(SystemItem.SYNC to Visibility.NEVER)) }
        spinner.assertDoesNotExist()
        compose.runOnIdle {
            settings.value = StatusSettings(enabled = true)
            readings.value = readings.value.copy(syncing = false)
        }
        spinner.assertDoesNotExist()
    }

    @Test fun stripShowsUpdateSlotWhenPending() {
        val readings = mutableStateOf(SystemReadings(NetworkKind.WIFI))
        compose.setContent {
            OverwatchTheme {
                StatusStrip(StatusSettings(enabled = true), emptyList(), VisibleItems(system = SystemItem.entries.toSet()), readings.value)
            }
        }
        fun searchRight() = compose.onNodeWithContentDescription("Search").fetchSemanticsNode().boundsInRoot.right
        val withoutUpdate = searchRight()
        compose.onNodeWithContentDescription("Update Available").assertDoesNotExist()
        compose.runOnIdle { readings.value = SystemReadings(NetworkKind.WIFI, updatePending = true) }
        compose.waitForIdle()
        val search = searchRight()
        val update = compose.onNodeWithContentDescription("Update Available").fetchSemanticsNode().boundsInRoot.left
        val bell = compose.onNodeWithContentDescription("Notifications").fetchSemanticsNode().boundsInRoot.left
        assertTrue(search < withoutUpdate)
        assertTrue(search <= update)
        assertTrue(update < bell)
    }
}
