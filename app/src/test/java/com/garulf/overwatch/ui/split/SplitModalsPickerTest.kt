package com.garulf.overwatch.ui.split

import android.app.Application
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.ui.PickerState
import com.garulf.overwatch.profile.ui.ProfilePicker
import com.garulf.overwatch.profile.ui.profileTag
import com.garulf.overwatch.ui.LocalProfilePickerOpen
import com.garulf.overwatch.ui.modal.CHOICE_MODAL_TAG
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private val modalUi = SplitButtonUi<String, String>(
    label = "Play",
    tone = SplitTone.PLAY,
    default = "moonlight",
    rows = listOf(
        SplitRow.Pick("steamlink", "Stream via Steam Link"),
        SplitRow.Pick("moonlight", "Stream via Moonlight"),
        SplitRow.Divider,
        SplitRow.Action("open", "Open Moonlight"),
        SplitRow.Divider,
        SplitRow.Action("props", "Properties..."),
    ),
)

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SplitModalsPickerTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val picks = mutableListOf<String>()
    private val actions = mutableListOf<String>()

    @Before
    fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    @Test
    fun profilePickerTakesFocusAndNoHiddenRowStaysLive() {
        var pickerOpen by mutableStateOf(false)
        val profilePicks = mutableListOf<String>()
        compose.setContent {
            OverwatchTheme {
                CompositionLocalProvider(LocalProfilePickerOpen provides pickerOpen) {
                    val modals = rememberSplitModalState()
                    Box {
                        SplitButton(modalUi, onPlay = {}, modals = modals)
                        GearButton(modals)
                        SplitModals(modalUi, "Play from", "Team Fortress 2", modals, onPick = { picks += it }, onAction = { actions += it })
                        if (pickerOpen) {
                            ProfilePicker(
                                state = PickerState.Choosing(dismissible = false, focus = null),
                                profiles = listOf(OWNER_SEED),
                                active = OWNER_SEED.id,
                                onPick = { profilePicks += it.value },
                                onAdd = {}, onDigit = {}, onDelete = {}, onBack = {},
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag(SPLIT_GEAR_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertExists()

        pickerOpen = true
        compose.waitForIdle()
        compose.onNodeWithTag(profileTag(OWNER_SEED.id)).assertIsFocused()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()

        assertEquals(listOf<String>(), picks)
        assertEquals(listOf<String>(), actions)
        assertEquals(listOf(OWNER_SEED.id.value), profilePicks)
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertDoesNotExist()
    }
}
