package com.garulf.overwatch.screenshots

import android.app.Application
import android.content.Context
import android.view.View
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.next.library.NextLibraryScreen
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.ui.nextRailTag
import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.PlexBrowser
import com.garulf.overwatch.plex.PlexCollection
import com.garulf.overwatch.plex.PlexDetail
import com.garulf.overwatch.plex.PlexDiscovery
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexRating
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.PlexSection
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.plex.RatingSource
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.plex.ui.FakePlexLibrary
import com.garulf.overwatch.plex.ui.LibraryViewModel
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val MINUTE = 60_000L

/** Renders the Next interface's Movies and TV shows at the TV's 1920x1080. Writes PNGs only; it asserts nothing. */
@OptIn(ExperimentalTestApi::class)
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextLibraryScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val names = listOf(
        "Arrival", "Blue Harbor", "Cold Orbit", "Dust and Lanterns", "Every Other Sunday", "Far From the Mill",
        "Glasshouse", "Harbor Lights", "Iron Season", "Just One Winter", "Kestrel", "Low Tide", "Marrow", "Night Ferry",
    )
    private val colors = listOf(0xFF7FA08C, 0xFF3C6E8F, 0xFF6A4C93, 0xFFE8B04A, 0xFFB5543C, 0xFF2F5D50, 0xFF9DB4C8)
    private val films = names.mapIndexed { index, name ->
        plexItem("$index").copy(
            title = name,
            year = 2024 - index,
            thumb = "/poster/$index",
            art = "/art/$index",
            durationMs = (92 + index * 7) * MINUTE,
            resolution = "1080",
            viewOffsetMs = if (index == 0) 18 * MINUTE else 0,
            viewCount = if (index % 5 == 2) 1 else 0,
            summary = "A linguist is asked to talk to visitors who answer only in shapes, and finds that the answers change " +
                "the questions she thought she was asking. The longer she listens, the less certain she is of what comes " +
                "first, the sentence or the thing it describes.",
        )
    }
    private val shows = films.mapIndexed { index, film ->
        film.copy(kind = PlexKind.SHOW, durationMs = null, viewOffsetMs = 0, viewCount = 0, leafCount = 10, viewedLeafCount = index % 11)
    }
    private val episodes = shows.take(5).mapIndexed { index, show ->
        show.copy(
            ratingKey = "e$index", kind = PlexKind.EPISODE, title = "Chapter ${index + 1}", grandparentTitle = show.title,
            grandparentArt = show.art, thumb = show.art, parentIndex = 1, index = index + 1, durationMs = 48 * MINUTE, viewOffsetMs = 12 * MINUTE,
        )
    }
    private val art = FakeArtBook(
        plex = names.indices.flatMap { index ->
            val top = colors[index % colors.size].toInt()
            val foot = colors[(index + 3) % colors.size].toInt()
            listOf("/poster/$index" to FakeArt(top, names[index].uppercase(), foot), "/art/$index" to FakeArt(foot, "", top))
        }.toMap() + ("/logo/1" to FakeArt(0x00000000, "BLUE HARBOR")),
    )

    @Test
    fun movies() {
        render(PlexKind.MOVIE)
        capture("next-movies")
    }

    @Test
    fun moviesSecondRow() {
        render(PlexKind.MOVIE)
        press(Key.DirectionDown)
        press(Key.DirectionRight, times = 2)
        capture("next-movies-second-row")
    }

    @Test
    fun movieWithALogo() {
        render(PlexKind.MOVIE)
        press(Key.DirectionRight)
        capture("next-movies-logo")
    }

    @Test
    fun rail() {
        render(PlexKind.MOVIE)
        press(Key.DirectionLeft)
        capture("next-movies-rail")
    }

    @Test
    fun sortMenu() {
        render(PlexKind.MOVIE)
        openMenu("sort")
        capture("next-movies-sort")
    }

    @Test
    fun moviesAsAList() {
        render(PlexKind.MOVIE)
        openMenu("layout")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        capture("next-movies-list")
    }

    @Test
    fun collections() {
        render(PlexKind.MOVIE)
        openMenu("browse")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        capture("next-movies-collections")
    }

    @Test
    fun channels() {
        render(PlexKind.MOVIE)
        openMenu("browse")
        press(Key.DirectionDown, times = 3)
        press(Key.DirectionCenter)
        capture("next-movies-channels")
    }

    @Test
    fun tvShows() {
        render(PlexKind.SHOW)
        press(Key.DirectionDown)
        press(Key.DirectionRight, times = 3)
        capture("next-shows")
    }

    @Test
    fun continueWatching() {
        render(PlexKind.SHOW)
        openMenu("browse")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        capture("next-shows-continue")
    }

    @Test
    fun signedOut() {
        render(PlexKind.MOVIE, PlexStatus.SignedOut)
        capture("next-movies-signed-out")
    }

    private fun render(kind: PlexKind, status: PlexStatus = PlexStatus.Ready) {
        leaveTouchMode()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val imageLoader = fakeImageLoader(context, art)
        val sceneLoader = NextSceneLoader(context, imageLoader, worker = Dispatchers.Unconfined)
        val items = if (kind == PlexKind.SHOW) shows else films
        val library = FakePlexLibrary().apply {
            libraryItems.value = items
            this.status.value = status
            if (kind == PlexKind.SHOW) continueItems.value = episodes
            onRefreshItem = { key -> ItemRefresh.Ok(detail((items + episodes).first { it.ratingKey == key })) }
        }
        val viewModel = LibraryViewModel(kind, OWNER_PROFILE, library, Dispatchers.Unconfined, browser = browser(kind))
        compose.setContent {
            OverwatchTheme {
                modes.Page {
                    NextLibraryScreen(
                        kind = kind,
                        viewModel = viewModel,
                        imageLoader = imageLoader,
                        sceneLoader = sceneLoader,
                        overlayOpen = false,
                        onShellEvent = {},
                        onOpenPage = {},
                        onSignIn = {},
                        onOpenSettings = {},
                        worker = Dispatchers.Unconfined,
                    )
                }
            }
        }
        settle()
    }

    private fun browser(kind: PlexKind) = PlexBrowser(
        enabled = flowOf(true),
        viewer = flowOf(PlexViewer(OWNER_PROFILE, "test", null, true)),
        discover = { PlexDiscovery(listOf(PlexSection("10", kind, "Films")), emptyList()) },
        collections = {
            listOf(
                PlexCollection("90", "Heists", "/poster/3", "Films", 6),
                PlexCollection("91", "Road Trips", "/poster/4", "Films", 12),
                PlexCollection("92", "Winter Nights", "/poster/9", "Films", 9),
            )
        },
        contents = { _, _ -> films.take(4) },
        history = flowOf(films.take(3)),
        refreshHistory = {},
        kind = kind,
    )

    private fun detail(item: PlexItem) = PlexDetail(
        item = item,
        partId = null,
        streams = emptyList(),
        versionCount = 1,
        onDeck = null,
        clearLogo = "/logo/1".takeIf { item.ratingKey == "1" },
        rich = PlexRichDetail(ratings = listOf(PlexRating(RatingSource.IMDB, critic = false, value = 7.8)), audio = "English (EAC3 5.1)"),
    )

    private fun openMenu(row: String) {
        compose.onNodeWithTag(nextRailTag(row)).requestFocus()
        press(Key.DirectionCenter)
    }

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        compose.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    private fun settle() = repeat(6) {
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
    }

    private fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private val modes = BothModes(settle = ::settle) { name ->
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    private fun capture(name: String) = modes.capture(name)
}
