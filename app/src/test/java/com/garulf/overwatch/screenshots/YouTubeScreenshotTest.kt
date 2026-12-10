package com.garulf.overwatch.screenshots

import android.app.Application
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.VideoFilter
import com.garulf.overwatch.youtube.YouTubeStatus
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.play.VideoLauncher
import com.garulf.overwatch.youtube.play.VideoStart
import com.garulf.overwatch.youtube.ui.FakeYouTube
import com.garulf.overwatch.youtube.ui.YouTubeScreen
import com.garulf.overwatch.youtube.ui.YouTubeViewModel
import com.garulf.overwatch.youtube.ui.videoTag
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val HOUR = 3_600_000L
private const val DAY = 24 * HOUR
private val NOW = Instant.parse("2026-12-09T18:00:00Z")
private const val OUT_DIR = "build/outputs/roborazzi"

/** Renders the YouTube screen at 1920x1080 with code-drawn thumbnails; writes PNGs only. */
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
internal class YouTubeScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val palette = listOf(0xFF4A6B8C, 0xFF8A6A3C, 0xFF2E6E5A, 0xFFC9A227, 0xFF7A3C4F, 0xFF3C4F7A, 0xFF5C4A8C, 0xFF6B5A44)
        .map { it.toInt() }
    private val channels = listOf("Test Channel One", "Test Channel Two", "Test, Channel Three")
    private val titles = listOf(
        "Building a quiet mechanical keyboard from scratch",
        "Why this old synth still sounds better",
        "A walk through the new office",
        "Restoring a 1989 handheld",
        "Ten tiny tricks for faster builds",
        "The best of the weekend",
        "How a lighthouse lens works",
        "Reading the whole manual: part two",
        "We tested every cable we own",
        "Small studio tour",
        "Cooking with one pan",
        "Notes from a long train trip",
    )
    private val ages = listOf(2 * HOUR, 20 * HOUR, DAY + 4 * HOUR, 2 * DAY, 3 * DAY, 5 * DAY, 9 * DAY, 12 * DAY, 15 * DAY, 20 * DAY, 30 * DAY, 40 * DAY)
    private val videos = titles.mapIndexed { i, title ->
        YouTubeVideo("v00000000${(i + 1).toString().padStart(2, '0')}", ChannelId("UC000000000000000000000${i % 3 + 1}"), channels[i % 3], title, NOW.toEpochMilli() - ages[i])
    }
    private val art = FakeArtBook(
        youtube = videos.associate { it.videoId to FakeArt(palette[it.videoId.takeLast(2).toInt() % palette.size], it.channelTitle.orEmpty().uppercase()) },
    )

    @Test
    fun all() {
        render(FakeYouTube(videos))
        focus(videos[1])
        capture("youtube-all")
    }

    @Test
    fun week() {
        render(FakeYouTube(videos), VideoFilter.WEEK)
        focus(videos[1])
        capture("youtube-week")
    }

    @Test
    fun notSetUp() {
        render(FakeYouTube(emptyList(), YouTubeStatus.NotSetUp, channelCount = 0))
        capture("youtube-not-set-up")
    }

    @Test
    fun unreachable() {
        render(FakeYouTube(null, YouTubeStatus.Unreachable))
        capture("youtube-unreachable")
    }

    private fun render(library: FakeYouTube, filter: VideoFilter = VideoFilter.ALL) {
        leaveTouchMode()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val launcher = VideoLauncher({ VideoStart.APP }, { _, _, _ -> }, { NOW })
        val viewModel = YouTubeViewModel(ProfileId("owner"), library, launcher, { NOW }, { ZoneOffset.UTC }, Dispatchers.Unconfined)
        viewModel.setFilter(filter)
        compose.setContent {
            OverwatchTheme {
                Box(Modifier.fillMaxSize().background(OverwatchColors.Background)) {
                    YouTubeScreen(viewModel, fakeImageLoader(context, art), overlayOpen = false, onOpenMenu = {}, onAddChannels = {})
                }
            }
        }
        settle()
        Thread.sleep(SETTLE_MS)
        settle()
    }

    @OptIn(ExperimentalTestApi::class)
    private fun focus(video: YouTubeVideo) {
        compose.onNodeWithTag(videoTag(video.videoId)).requestFocus()
        settle()
    }

    private fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private fun settle() {
        repeat(6) {
            compose.mainClock.advanceTimeBy(250)
            compose.waitForIdle()
        }
    }

    private fun capture(name: String) {
        compose.onRoot().captureRoboImage("$OUT_DIR/$name.png")
    }

    private companion object {
        const val SETTLE_MS = 300L
    }
}
