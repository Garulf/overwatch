package com.garulf.overwatch.status

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.garulf.overwatch.home.NetworkKind
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class StatusStripTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test fun singleChangeReservesOtherIconAndTitlePositions() {
        val door = Indicator("door", "Back door", "mdi:lock", -1, "locked")
        val alarm = Indicator("alarm", "Alarm", "mdi:shield", -1, "off")
        val all = VisibleItems(setOf("door", "alarm"), SystemItem.entries.toSet())
        val visible = mutableStateOf(all)
        val count = mutableStateOf(2)
        compose.setContent {
            OverwatchTheme {
                StatusStrip(StatusSettings(enabled = true), listOf(door, alarm), visible.value, NetworkKind.WIFI, null, count.value)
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
}
