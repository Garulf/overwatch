package com.garulf.overwatch.profile.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class UserSwitchSplashTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun explainsTheSwitchThenTheRemoteDelay() {
        val reconnecting = mutableStateOf(false)
        compose.setContent { OverwatchTheme { UserSwitchSplash(reconnecting.value) } }
        compose.onNodeWithText("Switching profiles…").assertIsDisplayed()
        compose.onNodeWithText("Bluetooth", substring = true).assertIsDisplayed()

        compose.runOnIdle { reconnecting.value = true }
        compose.onNodeWithText("Switching profiles…").assertDoesNotExist()
        compose.onNodeWithText("Reconnecting remote…").assertIsDisplayed()
        compose.onNodeWithText("Bluetooth", substring = true).assertIsDisplayed()
    }

    @Test
    fun backAndTapsReachTheLauncherOnlyAfterTheSplashCloses() {
        val visible = mutableStateOf(true)
        var backs = 0
        var taps = 0
        compose.setContent {
            OverwatchTheme {
                Box {
                    BackHandler { backs++ }
                    Box(Modifier.fillMaxSize().clickable { taps++ })
                    if (visible.value) {
                        CompositionLocalProvider(LocalLowEffects provides true) { UserSwitchSplash(reconnecting = true) }
                    }
                }
            }
        }
        compose.onRoot().performTouchInput { click() }
        compose.runOnIdle {
            compose.activity.onBackPressedDispatcher.onBackPressed()
            assertEquals(0, backs)
            assertEquals(0, taps)
            visible.value = false
        }
        compose.onRoot().performTouchInput { click() }
        compose.runOnIdle {
            compose.activity.onBackPressedDispatcher.onBackPressed()
            assertEquals(1, backs)
            assertEquals(1, taps)
        }
    }
}
