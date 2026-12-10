package com.garulf.overwatch.plex.ui

import android.app.Application
import android.view.View
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.play.FULL_CAPS
import com.garulf.overwatch.plex.play.PlexHandoff
import com.garulf.overwatch.plex.play.plexDetail
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.ui.split.SPLIT_GEAR_TAG
import com.garulf.overwatch.ui.theme.OverwatchTheme
import java.time.Instant
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ShowPageFocusTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val handoff = PlexHandoff({ _, _ -> true }, { _, _, _ -> }, { "machine" }, { Instant.EPOCH })
    private val seasons = listOf(seasonItem("11", 1), seasonItem("12", 2))
    private val seasonOne = listOf(episodeItem("101", 1, 1), episodeItem("102", 1, 2))
    private val seasonTwo = listOf(episodeItem("201", 2, 1), episodeItem("202", 2, 2))
    private val library = FakePlexLibrary(showItem()).apply {
        childItems.value = mapOf("5" to seasons, "11" to seasonOne, "12" to seasonTwo)
        onRefreshItem = { ItemRefresh.Ok(plexDetail(showItem())) }
    }

    @Before
    fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private fun render(): ShowViewModel {
        val viewModel = ShowViewModel("5", ProfileId("owner"), library, FakePlayDefaults(), handoff, FULL_CAPS)
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent { OverwatchTheme { ShowPage(viewModel, loader, onOpenPage = {}, now = { 0L }) } }
        settle()
        return viewModel
    }

    private fun settle() = repeat(6) {
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
    }

    @Test
    fun losingTheSplitRowMovesFocusToTheFirstEpisode() {
        val viewModel = render()
        viewModel.selectSeason("12")
        settle()
        compose.onNodeWithTag(SPLIT_GEAR_TAG).requestFocus()
        settle()
        compose.onNodeWithTag(SPLIT_GEAR_TAG).assertIsFocused()

        library.childItems.value = mapOf("5" to seasons, "11" to emptyList(), "12" to seasonTwo)
        settle()

        compose.onNodeWithTag(SPLIT_GEAR_TAG).assertDoesNotExist()
        compose.onNodeWithTag(episodeTag("201")).assertIsFocused()
    }

    @Test
    fun losingTheSplitRowWithoutEpisodesMovesFocusToTheFirstSeasonPill() {
        render()
        compose.onNodeWithTag(SPLIT_GEAR_TAG).requestFocus()
        settle()
        compose.onNodeWithTag(SPLIT_GEAR_TAG).assertIsFocused()

        library.childItems.value = mapOf("5" to seasons, "11" to emptyList(), "12" to seasonTwo)
        settle()

        compose.onNodeWithTag(SPLIT_GEAR_TAG).assertDoesNotExist()
        compose.onNodeWithTag(seasonPillTag("11")).assertIsFocused()
    }
}
