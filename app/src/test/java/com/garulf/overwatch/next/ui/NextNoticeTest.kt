package com.garulf.overwatch.next.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.home.ToastBar
import com.garulf.overwatch.home.ToastContent
import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.LauncherDisplay
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val PIXEL_ROUNDING = 1f

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextNoticeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var content by mutableStateOf<ToastContent?>(null)

    private fun show(style: InterfaceStyle, toast: ToastContent) {
        content = toast
        compose.setContent {
            OverwatchTheme {
                LauncherDisplay(DisplaySettings(interfaceStyle = style)) {
                    Box(Modifier.fillMaxSize()) { ToastBar(content, Modifier.align(Alignment.BottomEnd)) }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun textIndent(text: String) =
        (compose.onNodeWithText(text).getBoundsInRoot().left - compose.onNodeWithTag(NEXT_NOTICE_TAG).getBoundsInRoot().left).value

    @Test
    fun aNoticeSitsInTheTopRightCornerWhateverThePageAsksFor() {
        show(InterfaceStyle.NEXT, ToastContent("Ready to stream.", "Living Room PC", family = NoticeFamily.SYSTEM))
        val notice = compose.onNodeWithTag(NEXT_NOTICE_TAG).getBoundsInRoot()
        assertEquals(80f, notice.top.value, PIXEL_ROUNDING)
        assertEquals(900f, notice.right.value, PIXEL_ROUNDING)
        assertEquals(600f, notice.left.value, PIXEL_ROUNDING)
    }

    @Test
    fun bigPictureKeepsItsToastAtTheBottom() {
        show(InterfaceStyle.BIG_PICTURE, ToastContent("Ready to stream."))
        compose.onNodeWithTag(NEXT_NOTICE_TAG).assertDoesNotExist()
        assertTrue(compose.onNodeWithText("Ready to stream.").getBoundsInRoot().top > 400.dp)
    }

    @Test
    fun aNoticeWithoutAnAppIconShowsItsKindBesideTheText() {
        show(InterfaceStyle.NEXT, ToastContent("Ready to stream.", family = NoticeFamily.SYSTEM))
        assertEquals(62f, textIndent("Ready to stream."), PIXEL_ROUNDING)
    }

    @Test
    fun aPagesOwnMessageStartsAtTheEdge() {
        show(InterfaceStyle.NEXT, ToastContent("Added to My Apps"))
        assertEquals(14f, textIndent("Added to My Apps"), PIXEL_ROUNDING)
    }

    @Test
    fun aNoticeLeavesWhenItsTimeIsUp() {
        show(InterfaceStyle.NEXT, ToastContent("Added to My Apps"))
        compose.runOnIdle { content = null }
        compose.waitForIdle()
        compose.onNodeWithTag(NEXT_NOTICE_TAG).assertDoesNotExist()
    }
}
