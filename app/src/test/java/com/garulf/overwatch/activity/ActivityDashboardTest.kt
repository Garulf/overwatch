package com.garulf.overwatch.activity

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.ui.ProfilesActions
import com.garulf.overwatch.settings.ui.ProfilesPane
import com.garulf.overwatch.steam.SteamStatus
import com.garulf.overwatch.ui.theme.OverwatchTheme
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ActivityDashboardTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val person = OWNER_SEED.copy(id = ProfileId("a"), name = "Alex")
    private val viewer = MutableStateFlow<ProfileId?>(person.id)
    private val changes = mutableListOf<Boolean>()

    private fun render(local: LocalActivity? = null, secondary: Boolean = false) {
        val apps = listOf(LaunchableApp("player", "Main", "Video player", true))
        val actions = ProfilesActions.Unavailable.copy(
            profiles = flowOf(listOf(OWNER_SEED, person)),
            active = person.id,
            returnToPicker = if (secondary) ({}) else null,
            activity = ActivityActions(
                person.id, viewer, { flowOf(Dashboard(local, apps, null, SteamStatus.NotSetUp)) },
                setEnabled = { changes += it },
            ),
        )
        compose.setContent {
            OverwatchTheme { Column { ProfilesPane(actions, unlocked = !secondary) } }
        }
    }

    @Test
    fun onlyTheActiveViewerCanOpenTheDashboardAndSwitchingDismissesIt() {
        viewer.value = null
        render()
        compose.onNodeWithText("My activity").assertDoesNotExist()
        compose.runOnIdle { viewer.value = person.id }
        compose.onNodeWithText("My activity").performClick()
        compose.onNodeWithText("Turn on daily totals to count app launches.").assertExists()
        compose.onNodeWithText("Save daily totals on this TV").performClick()
        compose.runOnIdle { viewer.value = OWNER_SEED.id }
        compose.onNodeWithText("My activity").assertDoesNotExist()
        compose.onNodeWithText("Save daily totals on this TV").assertDoesNotExist()
        assertEquals(listOf(true), changes)
    }

    @Test
    fun separateSignInCanChangePeriodsAndMustConfirmBeforeErasing() {
        val yesterday = LocalDate.now().toEpochDay() - 1
        render(LocalActivity(1, mapOf(yesterday to DailyTotals(74_000, mapOf("player" to 3)))), secondary = true)
        compose.onNodeWithText("My activity").performClick()
        compose.onNodeWithText("LAST 7 DAYS").assertIsSelected()
        compose.onNodeWithText("1m").assertExists()
        compose.onNodeWithText("Video player").assertExists()
        compose.onNodeWithText("TODAY").performClick()
        compose.onNodeWithText("TODAY").assertIsSelected()
        compose.onNodeWithText("Video player").assertDoesNotExist()
        compose.onNodeWithText("No app launches recorded in this period.").assertExists()
        compose.onNodeWithText("Save daily totals on this TV").performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals(emptyList<Boolean>(), changes) }
        compose.onNodeWithText("Save daily totals on this TV").performClick()
        compose.onNodeWithText("Turn off and erase").performClick()
        compose.runOnIdle { assertEquals(listOf(false), changes) }
    }
}
