package com.garulf.overwatch.quick

import android.app.Application
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NotificationsTabTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test
    fun anEmptyTabSaysThereAreNoNewNotifications() {
        compose.setContent { OverwatchTheme { NotificationsTab() } }
        compose.onNodeWithText("No new notifications").assertExists()
    }
}
