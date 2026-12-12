package com.garulf.overwatch.apps.ui

import android.app.Application
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class AppTileTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test
    fun labelShowsOnTheFirstFrameBeforeAnyBannerLoads() {
        compose.mainClock.autoAdvance = false
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        val app = LaunchableApp("pkg.alpha", "alpha.Main", "Alpha", isLeanback = true)
        compose.setContent { OverwatchTheme { AppTile(app, loader, onClick = {}) } }
        compose.onNodeWithText("Alpha").assertExists()
    }

    @Test
    fun labelStaysWhenTheBannerCannotLoad() {
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        val app = LaunchableApp("pkg.alpha", "alpha.Main", "Alpha", isLeanback = true)
        compose.setContent { OverwatchTheme { AppTile(app, loader, onClick = {}) } }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Alpha").assertExists()
    }
}
