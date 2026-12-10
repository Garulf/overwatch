package com.garulf.overwatch.shell

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.garulf.overwatch.profile.ProfileId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ProfileChangeEffectTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test
    fun activeChangeFromImportResetsShell() {
        val active = mutableStateOf(ProfileId("owner"))
        var shell = ShellState(Section.GAMES, Overlay.Search, listOf(Page.Game("440")))
        var calls = 0
        compose.setContent {
            ProfileChangeEffect(active.value) {
                calls++
                shell = reduce(shell, ShellEvent.ProfileSwitched)
            }
        }
        compose.waitForIdle()
        assertEquals(0, calls)

        active.value = ProfileId("p00000001")
        compose.waitForIdle()

        assertEquals(1, calls)
        assertEquals(ShellState(), shell)
    }
}
