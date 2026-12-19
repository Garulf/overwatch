package com.garulf.overwatch.power

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Composable
internal fun rememberTestSleepTimer(admin: Boolean = false): SleepTimer {
    val scope = rememberCoroutineScope()
    return remember(admin) {
        SleepTimer(scope, MutableStateFlow(OWNER_PROFILE), PowerController({ admin }, {}))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class BedtimeMenuTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun selectingExtendingAndCancellingRestoreBedtimeFocus() {
        compose.setContent {
            OverwatchTheme { PowerMenu(rememberTestSleepTimer(admin = true), OWNER_PROFILE) {} }
        }
        compose.onNodeWithText("Bedtime").performClick()
        compose.onNodeWithText("Sleep in 15 minutes").assertIsFocused()
        compose.onNodeWithText("Sleep in 30 minutes").performClick()
        compose.onNodeWithText("30 min left").assertIsFocused().performClick()
        compose.onNodeWithText("Extend by 15 minutes").assertIsFocused().performClick()
        compose.onNodeWithText("45 min left").assertIsFocused().performClick()
        compose.onNodeWithText("Cancel timer").performClick()
        compose.onNodeWithText("Sleep timer").assertIsFocused()
    }

    @Test
    fun unavailableSleepExplainsSetupAndOffersBack() {
        compose.setContent {
            OverwatchTheme { PowerMenu(rememberTestSleepTimer(), OWNER_PROFILE) {} }
        }
        compose.onNodeWithText("Bedtime").performClick()
        compose.onNodeWithText(SLEEP_SETUP_MESSAGE).assertExists()
        compose.onNodeWithText("Sleep in 15 minutes").assertDoesNotExist()
        compose.onNodeWithText("Back").assertIsFocused().performClick()
        compose.onNodeWithText("Bedtime").assertIsFocused()
    }
}
