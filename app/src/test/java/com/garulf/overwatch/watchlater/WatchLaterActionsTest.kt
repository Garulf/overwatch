package com.garulf.overwatch.watchlater

import android.app.Application
import android.view.View
import android.view.ViewConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.home.band.BandCapsule
import com.garulf.overwatch.home.band.bandCardTag
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.plex.ui.PosterCard
import com.garulf.overwatch.plex.ui.posterTag
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.footer.FooterButton
import com.garulf.overwatch.ui.footer.WithFooter
import com.garulf.overwatch.ui.footer.footerGlyphTag
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.ui.VideoCard
import com.garulf.overwatch.youtube.ui.VideoCardUi
import com.garulf.overwatch.youtube.ui.videoTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class WatchLaterActionsTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val libraryId = "a".repeat(64)
    private var titles by mutableStateOf(emptyMap<String, SavedTitle>())
    private var clicks = 0

    private fun render(tag: String, content: @Composable (ImageLoader) -> Unit) {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent {
            val actions = WatchLaterActions(WatchLaterState(titles, libraryId, true)) { key, title ->
                titles = if (title == null) titles - key else titles + (key to SavedTitle(title, 1))
            }
            OverwatchTheme {
                CompositionLocalProvider(LocalWatchLater provides actions, LocalLowEffects provides true) {
                    WithFooter { content(loader) }
                }
            }
        }
        compose.onNodeWithTag(tag).requestFocus()
        compose.onNodeWithTag(tag).assertIsFocused()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(1, clicks)
    }

    private fun hold(label: String) {
        compose.onNodeWithTag(footerGlyphTag(FooterButton.HoldOk)).assertExists()
        compose.onNodeWithText(label).assertExists()
        compose.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        compose.mainClock.advanceTimeBy(ViewConfiguration.getLongPressTimeout() + 100L)
        compose.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(1, clicks)
    }

    @Test
    fun plexPostersOfferSaveThenRemoveWithoutOpeningOnRelease() {
        val show = plexItem("101", PlexKind.SHOW)
        render(posterTag(show.ratingKey)) { PosterCard(show, 100.dp, it, { clicks++ }, {}) }
        compose.onNodeWithContentDescription("Plex").assertExists()
        hold("SAVE TO WATCH LATER")
        assertEquals(show.title, titles.getValue("show/$libraryId/101").title)
        hold("REMOVE FROM WATCH LATER")
        assertTrue(titles.isEmpty())
    }

    @Test
    fun youtubeCardsKeepResumeAndOfferSaveThenRemove() {
        val video = YouTubeVideo("1234567890a", ChannelId(""), null, "Title", 0)
        render(videoTag(video.videoId)) {
            VideoCard(VideoCardUi(video, "", resumeAtMs = 12000), 190.dp, it, { clicks++ }, {})
        }
        compose.onNodeWithText("RESUME").assertExists()
        hold("SAVE TO WATCH LATER")
        assertEquals(video.title, titles.getValue("youtube/1234567890a").title)
        hold("REMOVE FROM WATCH LATER")
        assertTrue(titles.isEmpty())
    }

    @Test
    fun homeOffersRemovalWhenTheMovieIsMissing() {
        titles = mapOf("movie/$libraryId/25" to SavedTitle("Missing movie", 1))
        val card = watchLaterCards(titles, emptyList(), null).single()
        render(bandCardTag(card.key)) { BandCapsule(card, it, true, { clicks++ }) }
        hold("REMOVE FROM WATCH LATER")
        assertTrue(titles.isEmpty())
    }
}
