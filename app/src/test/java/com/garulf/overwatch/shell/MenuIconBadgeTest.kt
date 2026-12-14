package com.garulf.overwatch.shell

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertCountEquals
import com.garulf.overwatch.update.ui.UPDATE_BADGE_TAG
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class MenuIconBadgeTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test
    fun menuSettingsIconSwaps() {
        val pending = mutableStateOf(false)
        compose.setContent {
            SideMenu(current = MenuItem.HOME, onChoose = {}, onClose = {}, settingsBadge = pending.value)
        }
        compose.onAllNodesWithTag(UPDATE_BADGE_TAG, useUnmergedTree = true).assertCountEquals(0)
        compose.runOnIdle { pending.value = true }
        compose.onAllNodesWithTag(UPDATE_BADGE_TAG, useUnmergedTree = true).assertCountEquals(1)
    }
}
