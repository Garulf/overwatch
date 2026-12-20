package com.garulf.overwatch.plex.ui

import android.app.Application
import android.view.View
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.play.FULL_CAPS
import com.garulf.overwatch.plex.play.PlexHandoff
import com.garulf.overwatch.plex.play.plexDetail
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.split.SPLIT_MAIN_TAG
import com.garulf.overwatch.ui.theme.OverwatchTheme
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SeasonPageTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val handoff = PlexHandoff({ _, _ -> true }, { _, _, _ -> }, { "machine" }, { Instant.EPOCH })
    private val season = seasonItem("11", 1).copy(parentTitle = "Severance")
    private val episodes = (1..4).map { episodeItem("10$it", 1, it) }
    private val library = FakePlexLibrary(season, showItem()).apply {
        childItems.value = mapOf("11" to episodes)
        onRefreshItem = { key -> ItemRefresh.Ok(plexDetail(if (key == "11") season else showItem())) }
    }
    private var openPage by mutableStateOf<Page?>(null)
    private val opened = mutableListOf<Page>()

    @Before
    fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private fun render() {
        val viewModel = SeasonViewModel("11", ProfileId("owner"), library, FakePlayDefaults(), handoff, FULL_CAPS)
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent { OverwatchTheme { Host(viewModel, loader) } }
        settle()
    }

    @Composable
    private fun Host(viewModel: SeasonViewModel, loader: ImageLoader) {
        val holder = rememberSaveableStateHolder()
        if (openPage == null) {
            holder.SaveableStateProvider("season") {
                SeasonPage(viewModel, loader, onOpenPage = { opened += it; openPage = it }, now = { 0L })
            }
        } else {
            Box(Modifier.testTag(OTHER_PAGE).focusable())
        }
    }

    private fun settle() = repeat(6) {
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    @Test
    fun opensOnPlayWithTheSeasonsEpisodesBelow() {
        render()
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertIsFocused()
        episodes.forEach { compose.onNodeWithTag(episodeTag(it.ratingKey)).assertExists() }
    }

    @Test
    fun anEpisodeOpensItsDetailsAndFocusComesBackToIt() {
        render()
        compose.onNodeWithTag(episodeTag("101")).requestFocus()
        settle()
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        compose.onNodeWithTag(episodeTag("103")).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf<Page>(Page.Details("103")), opened)
        compose.runOnIdle { openPage = null }
        settle()
        compose.onNodeWithTag(episodeTag("103")).assertIsFocused()
    }

    private companion object {
        const val OTHER_PAGE = "other-page"
    }
}
