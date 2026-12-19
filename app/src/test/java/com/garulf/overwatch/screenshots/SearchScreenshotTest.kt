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
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.steamEntry
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.plexItem
import com.garulf.overwatch.search.SearchResult
import com.garulf.overwatch.search.SearchScreen
import com.garulf.overwatch.search.SearchViewModel
import com.garulf.overwatch.search.searchResultTag
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val OUT_DIR = "build/outputs/roborazzi"

/** Renders Search with results and with none, at 1920x1080 with code-drawn art; writes PNGs only. */
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SearchScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val palette = listOf(0xFF4FB8D8, 0xFF8A6A3C, 0xFF2E6E5A, 0xFFC9A227, 0xFF7A3C4F, 0xFF3C4F7A, 0xFF5C4A8C, 0xFF6B5A44)
        .map { it.toInt() }
    private val apps = listOf("Moonlight", "Moon Reader").mapIndexed { i, label -> LaunchableApp("pkg.$i", "$i.Main", label, isLeanback = true) }
    private val movies = listOf("Moon", "Moonrise Kingdom", "Moonlight").mapIndexed { i, title ->
        plexItem(ratingKey = "${10 + i}", kind = PlexKind.MOVIE, title = title).copy(art = "/art/${10 + i}")
    }
    private val show = plexItem(ratingKey = "20", kind = PlexKind.SHOW, title = "Moon Knight").copy(art = "/art/20")
    private val games = listOf(steamEntry(620, "Moonlighter"), steamEntry(630, "Moons of Madness"))
    private val videos = listOf("Moon landing restored", "Moonlit night drive").mapIndexed { i, title ->
        YouTubeVideo("v00000000${i + 1}0", ChannelId("UC0000000000000000000001"), "Test Channel One", title, 0L)
    }
    private val art = FakeArtBook(
        banners = apps.withIndex().associate { (i, app) -> app.packageName to FakeArt(palette[i], app.label.uppercase()) },
        plex = (10..20).associate { "/art/$it" to FakeArt(palette[it % palette.size], "ART $it") },
        steam = games.withIndex().associate { (i, game) ->
            SteamArt(game.steam!!.appId, SteamArtKind.HEADER) to FakeArt(palette[(i + 4) % palette.size], game.title.uppercase())
        },
        youtube = videos.withIndex().associate { (i, video) -> video.videoId to FakeArt(palette[(i + 6) % palette.size], "VIDEO ${i + 1}") },
    )

    @Test
    fun emptyQuery() {
        render("")
        capture("search-start")
    }

    @Test
    fun results() {
        render("moon")
        focus(SearchResult.Media(movies[1]))
        capture("search-results")
    }

    @Test
    fun noResults() {
        render("zzzz")
        capture("search-no-results")
    }

    private fun render(query: String) {
        leaveTouchMode()
        val viewModel = SearchViewModel(
            apps = MutableStateFlow(apps),
            movies = MutableStateFlow(movies),
            shows = MutableStateFlow(listOf(show)),
            games = MutableStateFlow(games),
            launchApp = { LaunchResult.Started },
            openPage = {},
            rankDispatcher = Dispatchers.Unconfined,
            videos = MutableStateFlow(videos),
        )
        val loader = fakeImageLoader(ApplicationProvider.getApplicationContext(), art)
        compose.setContent {
            OverwatchTheme { Box(Modifier.fillMaxSize().background(OverwatchColors.Background)) { SearchScreen(viewModel, loader) } }
        }
        compose.runOnUiThread { viewModel.setQuery(query) }
        settle()
    }

    @OptIn(ExperimentalTestApi::class)
    private fun focus(result: SearchResult) {
        compose.onNodeWithTag(searchResultTag(result)).requestFocus()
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
}
