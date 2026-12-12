package com.garulf.overwatch.ui.sound

import android.app.Application
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import com.garulf.overwatch.home.ToastBar
import com.garulf.overwatch.ui.TabPill
import com.garulf.overwatch.ui.modal.ChoiceModal
import com.garulf.overwatch.ui.modal.ModalRow
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SharedComponentSoundsTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val played = mutableListOf<UiSound>()
    private val frames = ManualFrames()
    private val sounds = UiSounds(player = { played += it }, settings = { SoundSettings() }, afterFrames = frames::schedule)

    private fun render(content: @Composable () -> Unit) {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        compose.setContent {
            OverwatchTheme {
                CompositionLocalProvider(LocalUiSounds provides sounds) {
                    Box(Modifier.fillMaxSize().uiSoundKeys()) { content() }
                }
            }
        }
        settle()
    }

    private fun settle(): List<UiSound> {
        compose.waitForIdle()
        frames.pass()
        return played.toList().also { played.clear() }
    }

    @Test
    fun aChoiceModalShowsAndHides() {
        var open by mutableStateOf(false)
        render {
            if (open) ChoiceModal("Play from", listOf(listOf(ModalRow(1, "Start"))), onChoose = { open = false }, onDismiss = { open = false })
        }
        open = true
        assertEquals(listOf(UiSound.SHOW_MODAL), settle())
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals(listOf(UiSound.HIDE_MODAL), settle())
    }

    @Test
    fun aToastPlaysWhenItAppears() {
        var message by mutableStateOf<String?>(null)
        render { ToastBar(message, Modifier) }
        message = "Saved"
        assertEquals(listOf(UiSound.TOAST), settle())
        message = null
        assertEquals(emptyList<UiSound>(), settle())
    }

    @Test
    fun focusingAnotherPillChangesTabsInsteadOfBasicNav() {
        var selected by mutableStateOf(0)
        render {
            Row {
                (0 until 2).forEach { index ->
                    TabPill("Tab $index", selected = selected == index, onFocused = { selected = index }, modifier = Modifier.testTag("pill-$index"))
                }
            }
        }
        compose.onNodeWithTag("pill-0").requestFocus()
        settle()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        assertEquals(listOf(UiSound.CHANGE_TABS), settle())
        compose.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        assertEquals(listOf(UiSound.CHANGE_TABS), settle())
    }
}
