package com.garulf.overwatch.shell

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.garulf.overwatch.notify.Notice
import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.notify.NoticeTarget
import com.garulf.overwatch.ui.DEFAULT_MESSAGE_MS
import com.garulf.overwatch.ui.TOAST_GAP_MS
import com.garulf.overwatch.ui.TOAST_MOTION_MS
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NoticeToastTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val arrivals = MutableSharedFlow<Notice>(extraBufferCapacity = 64)

    private fun notice(family: NoticeFamily, title: String, key: String = "k-$title") = Notice(
        key = key,
        family = family,
        title = title,
        body = "Made-up body",
        packageName = null,
        postedAt = 0,
        firstSeenAt = null,
        target = NoticeTarget.SystemIntent(key),
    )

    private fun render(enabled: Boolean = true, screenToastShowing: () -> Boolean = { false }) {
        compose.setContent {
            OverwatchTheme { NoticeToastHost(arrivals, enabled, screenToastShowing()) }
        }
        compose.waitForIdle()
    }

    private fun arrive(notice: Notice) {
        compose.runOnIdle { check(arrivals.tryEmit(notice)) }
    }

    private fun waitForText(text: String) {
        compose.waitUntil(timeoutMillis = 5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun systemArrivalShowsToastWithTitleAndBody() {
        render()
        arrive(notice(NoticeFamily.SYSTEM, "Made-up title"))
        waitForText("Made-up title")
        compose.onNodeWithText("Made-up body").assertExists()
    }

    @Test
    fun gameHostArrivalShowsNoToast() {
        render()
        arrive(notice(NoticeFamily.GAME_HOST, "Made-up PC is online"))
        arrive(notice(NoticeFamily.SYSTEM, "Made-up marker"))
        waitForText("Made-up marker")
        compose.onNodeWithText("Made-up PC is online").assertDoesNotExist()
    }

    @Test
    fun showToastsOffShowsNone() {
        render(enabled = false)
        arrive(notice(NoticeFamily.SYSTEM, "Made-up title"))
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        compose.onNodeWithText("Made-up title").assertDoesNotExist()
    }

    @Test
    fun movieNightDropsShowingQueuedAndIncomingToastsAndResumesWithTheCurrentPreference() {
        val shell = ShellViewModel(flowOf(false))
        var enabled by mutableStateOf(true)
        compose.setContent {
            OverwatchTheme {
                ShellScreen(
                    viewModel = shell,
                    home = {}, apps = {}, settings = {}, quickAccess = {}, search = {}, power = {},
                    noticeToast = { busy -> NoticeToastHost(arrivals, enabled, busy) },
                )
            }
        }
        arrive(notice(NoticeFamily.SYSTEM, "Showing"))
        waitForText("Showing")
        arrive(notice(NoticeFamily.SYSTEM, "Queued"))
        compose.runOnIdle { shell.dispatch(ShellEvent.StartMovieNight) }
        compose.onNodeWithText("Showing").assertDoesNotExist()
        arrive(notice(NoticeFamily.SYSTEM, "Muted"))
        compose.onNodeWithText("Muted").assertDoesNotExist()
        compose.runOnIdle {
            enabled = false
            shell.dispatch(ShellEvent.Back)
        }
        arrive(notice(NoticeFamily.SYSTEM, "Still off"))
        compose.runOnIdle { enabled = true }
        arrive(notice(NoticeFamily.SYSTEM, "New arrival"))
        waitForText("New arrival")
        listOf("Showing", "Queued", "Muted", "Still off").forEach { compose.onNodeWithText(it).assertDoesNotExist() }
    }

    @Test
    fun noticeToastWaitsWhileScreenToastShows() {
        var screenToast by mutableStateOf(true)
        render(screenToastShowing = { screenToast })
        arrive(notice(NoticeFamily.SYSTEM, "Made-up title"))
        compose.mainClock.advanceTimeBy(DEFAULT_MESSAGE_MS * 2)
        compose.waitForIdle()
        compose.onNodeWithText("Made-up title").assertDoesNotExist()

        compose.runOnIdle { screenToast = false }
        waitForText("Made-up title")
    }

    @Test
    fun fiftyArrivalsOfOneKeyQueueOneToast() {
        render()
        repeat(50) { arrive(notice(NoticeFamily.SYSTEM, "Made-up update $it", key = "same")) }
        waitForText("Made-up update 0")

        val shown = mutableSetOf<String>()
        repeat(4) {
            compose.mainClock.advanceTimeBy(DEFAULT_MESSAGE_MS + TOAST_MOTION_MS + TOAST_GAP_MS)
            compose.waitForIdle()
            (1 until 50).forEach { i ->
                if (compose.onAllNodesWithText("Made-up update $i").fetchSemanticsNodes().isNotEmpty()) shown += "$i"
            }
        }
        assertEquals(emptySet<String>(), shown)
    }
}
