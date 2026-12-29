package com.garulf.overwatch.screenshots

import android.app.Application
import android.view.View
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.steamEntry
import com.garulf.overwatch.home.BackdropArtLoader
import com.garulf.overwatch.home.HomeScreen
import com.garulf.overwatch.home.HomeViewModel
import com.garulf.overwatch.home.NetworkKind
import com.garulf.overwatch.home.band.BandCard
import com.garulf.overwatch.home.band.bandCardTag
import com.garulf.overwatch.home.themes.MOVIE_THEMES
import com.garulf.overwatch.home.themes.RowSubject
import com.garulf.overwatch.home.themes.ThemedRow
import com.garulf.overwatch.home.themes.ThemedRows
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.watchlater.SavedTitle
import com.garulf.overwatch.watchlater.watchLaterCards
import com.garulf.overwatch.weather.WeatherState
import com.garulf.overwatch.ui.footer.WithFooter
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val HOUR = 3_600_000L
private val NOW = System.currentTimeMillis()
private const val OUT_DIR = "build/outputs/roborazzi"

/**
 * Renders Home at the TV's 1920x1080 (960x540 dp at 2 px per dp) with code-drawn art, for
 * comparing against the SteamOS references by eye. Writes PNGs only; it asserts nothing.
 */
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class HomeScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val apps = listOf(
        app("crossy", "Crossy Road"),
        app("netflix", "Netflix"),
        app("moonlight", "Moonlight"),
        app("perch", "Perch"),
    )

    private val movie = media("101", "Arrival", PlexKind.MOVIE, offsetMs = 40 * 60_000L)
    private val episode = media("202", "Pilot", PlexKind.EPISODE, show = "Severance")
    private val secondMovie = media("303", "Dune", PlexKind.MOVIE)

    private val stats = listOf(
        LaunchStat("owner", "app:pkg.crossy", NOW - 1 * HOUR, 3),
        LaunchStat("owner", "app:pkg.netflix", NOW - 3 * HOUR, 3),
        LaunchStat("owner", "app:pkg.moonlight", NOW - 5 * HOUR, 3),
        LaunchStat("owner", "app:pkg.perch", NOW - 30 * HOUR, 3),
    )

    private val portal = steamEntry(620, "Portal 2", lastPlayedAt = NOW - HOUR / 6, twoWeeksMin = 216)
    private val hades = steamEntry(1145360, "Hades", lastPlayedAt = NOW - 2 * HOUR)
    private val games = listOf(portal, hades)

    private val keyboardBuild = YouTubeVideo("v0000000001", ChannelId("UC0000000000000000000001"), "Test Channel One", "Building a quiet mechanical keyboard from scratch", NOW - HOUR / 3)
    private val oldSynth = YouTubeVideo("v0000000002", ChannelId("UC0000000000000000000002"), "Test Channel Two", "Why this old synth still sounds better", NOW - HOUR / 2)
    private val videos = listOf(keyboardBuild, oldSynth)

    private val newMovie = media("401", "Arrival of the Quiet Ships", PlexKind.MOVIE).copy(
        addedAt = NOW - 26 * HOUR,
        year = 2025,
        summary = "A linguist is asked to talk to visitors who answer only in shapes. Fake summary for the render.",
    )
    private val newEpisode = media("402", "The Long Hallway", PlexKind.EPISODE, show = "Severance").copy(
        addedAt = NOW - 3 * HOUR,
        summary = "Mark finds a door that was not there yesterday. Fake summary for the render.",
    )
    private val unwatchedMovie = media("403", "Dune", PlexKind.MOVIE).copy(
        addedAt = NOW - 20 * 24 * HOUR,
        year = 2021,
        summary = "A noble family takes over a desert planet. Fake summary for the render.",
    )
    private val oldGame = steamEntry(1145360, "Hades", lastPlayedAt = NOW - 30 * 24 * HOUR, foreverMin = 2400)
    private val art = FakeArtBook(
        youtube = mapOf(
            "v0000000001" to FakeArt(0xFF3C6E8F.toInt(), "TEST CHANNEL ONE"),
            "v0000000002" to FakeArt(0xFF8F5A3C.toInt(), "TEST CHANNEL TWO"),
        ),
        steam = mapOf(
            SteamArt(620, SteamArtKind.HEADER) to FakeArt(0xFF2B6E9E.toInt(), "PORTAL 2"),
            SteamArt(620, SteamArtKind.CAPSULE) to FakeArt(0xFF2B6E9E.toInt(), "PORTAL 2"),
            SteamArt(1145360, SteamArtKind.HEADER) to FakeArt(0xFF8E2C2C.toInt(), "HADES"),
            SteamArt(1145360, SteamArtKind.CAPSULE) to FakeArt(0xFF8E2C2C.toInt(), "HADES"),
        ),
        banners = mapOf(
            "pkg.crossy" to FakeArt(0xFF4FB8D8.toInt(), "CROSSY ROAD"),
            "pkg.netflix" to FakeArt(0xFF141414.toInt(), "NETFLIX"),
        ),
        icons = mapOf(
            "pkg.crossy" to FakeArt(0xFFE85B3A.toInt(), "CR"),
            "pkg.netflix" to FakeArt(0xFFB20710.toInt(), "N"),
            "pkg.moonlight" to FakeArt(0xFF4A5560.toInt(), "ML"),
            "pkg.perch" to FakeArt(0xFFE8B23A.toInt(), "P"),
        ),
        plex = mapOf(
            "/poster/101" to FakeArt(0xFF8A6A3C.toInt(), "ARRIVAL"),
            "/poster/202" to FakeArt(0xFF2E6E5A.toInt(), "SEVERANCE"),
            "/poster/303" to FakeArt(0xFFC9A227.toInt(), "DUNE"),
            "/art/101" to FakeArt(0xFF6B5A44.toInt(), "Arrival"),
            "/art/202" to FakeArt(0xFF2F5D50.toInt(), "Severance"),
            "/art/303" to FakeArt(0xFFB58E2A.toInt(), "Dune"),
            "/art/401" to FakeArt(0xFF3B4A6B.toInt(), "Quiet Ships"),
            "/art/402" to FakeArt(0xFF2F5D50.toInt(), "Severance"),
            "/art/403" to FakeArt(0xFFB58E2A.toInt(), "Dune"),
        ),
    )

    @Test
    fun heroFocused() {
        renderHome()
        focusShelfItem(0)
        capture("home-hero-focused")
    }

    @Test
    fun plexHeroFocused() {
        renderHome(continueItems = listOf(movie.copy(lastViewedAt = NOW - HOUR / 2), episode, secondMovie))
        focusShelfItem(0)
        capture("home-plex-hero-focused")
    }

    @Test
    fun gameHeroFocused() {
        renderHome(games = games)
        focusShelfItem(0)
        capture("home-game-hero-focused")
    }

    @Test
    fun gamePortraitFocused() {
        renderHome(games = games)
        focusShelfItem(1)
        capture("home-game-second-focused")
    }

    @Test
    fun videoHeroFocused() {
        renderHome(videos = videos)
        focusShelfItem(0)
        capture("home-video-hero-focused")
    }

    @Test
    fun videoPortraitFocused() {
        renderHome(videos = videos)
        focusShelfItem(1)
        capture("home-video-second-focused")
    }

    @Test
    fun secondItemFocused() {
        renderHome()
        focusShelfItem(1)
        capture("home-second-focused")
    }

    @Test
    fun thirdItemFocused() {
        renderHome()
        focusShelfItem(2)
        capture("home-third-focused")
    }

    @Test
    fun fifthItemFocused() {
        renderHome()
        focusShelfItem(4)
        capture("home-fifth-focused")
    }

    @Test
    fun lastItemFocused() {
        renderHome()
        focusShelfItem(6)
        capture("home-last-focused")
    }

    @Test
    fun bandWhatsNew() {
        renderBand()
        focusShelfItem(0)
        capture("home-band-whats-new")
    }

    @Test
    fun bandRecommended() {
        renderBand()
        focusShelfItem(0)
        pressKeys(listOf(Key.DirectionDown, Key.DirectionRight, Key.DirectionRight))
        capture("home-band-recommended")
    }

    @Test
    fun bandEmpty() {
        renderHome(videos = emptyList())
        focusShelfItem(0)
        pressKeys(listOf(Key.DirectionDown))
        capture("home-band-empty")
    }

    @Test
    fun bandFocused() {
        renderBand()
        focusShelfItem(0)
        pressKeys(listOf(Key.DirectionDown, Key.DirectionDown, Key.DirectionRight))
        capture("home-band-focused")
    }

    @Test
    fun savedVideosAndMovies() {
        val key = "youtube/${keyboardBuild.videoId}"
        val saved = mapOf(
            key to SavedTitle(keyboardBuild.title, NOW),
            "movie/${"a".repeat(64)}/${secondMovie.ratingKey}" to SavedTitle(secondMovie.title, NOW - HOUR),
        )
        renderHome(watchLater = watchLaterCards(saved, listOf(secondMovie), null))
        focusShelfItem(0)
        pressKeys(listOf(Key.DirectionDown))
        compose.onNodeWithTag(bandCardTag(key)).assertIsFocused()
        capture("home-watch-later")
    }

    @Test
    fun appsRowSlid() {
        renderBand(appList = rowApps)
        focusShelfItem(0)
        pressKeys(listOf(Key.DirectionDown, Key.DirectionDown, Key.DirectionDown))
        capture("home-apps-row-slid")
    }

    @Test
    fun appsRowTileFocused() {
        renderBand(appList = rowApps)
        focusShelfItem(0)
        pressKeys(listOf(Key.DirectionDown, Key.DirectionDown, Key.DirectionDown, Key.DirectionRight, Key.DirectionRight))
        capture("home-apps-row-focused")
    }

    @Test
    fun appsRowAllAppsFocused() {
        renderBand(appList = rowApps.take(3))
        focusShelfItem(0)
        pressKeys(listOf(Key.DirectionDown, Key.DirectionDown, Key.DirectionDown) + List(3) { Key.DirectionRight })
        capture("home-apps-row-all-apps")
    }

    @Test
    fun themedRow() {
        renderHome(recent = listOf(newMovie), unwatched = listOf(unwatchedMovie), themed = themedRows())
        pressKeys(listOf(Key.DirectionDown, Key.DirectionDown))
        capture("home-themed-shuffle")
        pressKeys(listOf(Key.DirectionRight))
        capture("home-themed-movie")
    }

    private fun themedRows() = ThemedRows(
        viewer = flowOf(PlexViewer(OWNER_PROFILE, "test", null, true)),
        builtInPlayer = flowOf(true),
        choose = { _, _ ->
            val movies = listOf(movie, secondMovie, newMovie, unwatchedMovie)
            listOf("90s-action", "family-fun").map { key ->
                ThemedRow(RowSubject.Theme(MOVIE_THEMES.first { it.key == key }), movies)
            }
        },
        all = { _, _, _ -> null },
        play = { _, _ -> false },
        library = { emptyList() },
        mayBeStreaming = { false },
    )

    @Test
    fun topBarFocused() {
        renderHome()
        focusShelfItem(0)
        pressKeys(listOf(Key.DirectionUp))
        capture("home-top-bar-focused")
    }

    private val rowApps = apps + listOf(
        app("plex", "Plex"),
        app("youtube", "YouTube"),
        app("termux", "Termux"),
        app("files", "Files"),
        app("settings", "Settings"),
    )

    private fun renderBand(appList: List<LaunchableApp> = apps) = renderHome(
        appList = appList,
        games = listOf(portal, oldGame),
        videos = videos,
        recent = listOf(newMovie, newEpisode),
        unwatched = listOf(unwatchedMovie),
    )

    @OptIn(ExperimentalTestApi::class)
    private fun pressKeys(keys: List<Key>) {
        keys.forEach {
            compose.onRoot().performKeyInput { pressKey(it) }
            settle()
        }
    }

    /** Focuses the hero, then walks right with the D-pad the way the remote would. */
    @OptIn(ExperimentalTestApi::class)
    private fun focusShelfItem(index: Int) {
        compose.onAllNodes(hasClickAction())[0].requestFocus()
        settle()
        repeat(index) {
            compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            settle()
        }
    }

    private fun renderHome(
        appList: List<LaunchableApp> = apps,
        continueItems: List<PlexItem> = listOf(movie, episode, secondMovie),
        games: List<GameEntry> = emptyList(),
        videos: List<YouTubeVideo> = emptyList(),
        recent: List<PlexItem> = emptyList(),
        unwatched: List<PlexItem> = emptyList(),
        watchLater: List<BandCard> = emptyList(),
        themed: ThemedRows? = null,
    ) {
        leaveTouchMode()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val imageLoader = fakeImageLoader(context, art)
        val viewModel = HomeViewModel(
            apps = MutableStateFlow(appList),
            launchStats = flowOf(stats + videos.map { LaunchStat("owner", "youtube:${it.videoId}", it.publishedAt, 1) }),
            appPrefs = flowOf(emptyList()),
            weather = MutableStateFlow(WeatherState(null, null, TemperatureUnit.CELSIUS)),
            lowEffects = flowOf(false),
            launchApp = { LaunchResult.Started },
            refreshWeather = {},
            continueWatching = flowOf(continueItems),
            games = flowOf(games),
            videos = flowOf(videos),
            now = { NOW },
            computeDispatcher = Dispatchers.Unconfined,
            recent = flowOf(recent),
            unwatched = flowOf(unwatched),
            watchLater = flowOf(watchLater),
            bandTick = flowOf(Unit),
            themed = themed,
        )
        compose.setContent {
            OverwatchTheme {
                WithFooter {
                    HomeScreen(
                        viewModel = viewModel,
                        network = MutableStateFlow(NetworkKind.WIFI),
                        imageLoader = imageLoader,
                        backdropLoader = BackdropArtLoader(context, imageLoader, worker = Dispatchers.Unconfined),
                        overlayOpen = false,
                        onShellEvent = {},
                        profile = OWNER_SEED,
                        onOpenProfiles = {},
                    )
                }
            }
        }
        settle()
    }

    /** A remote never puts the TV in touch mode, and Compose only focuses clickables outside it. */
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

    private fun app(id: String, label: String) = LaunchableApp("pkg.$id", "$id.Main", label, isLeanback = true)

    private fun media(
        key: String,
        title: String,
        kind: PlexKind,
        show: String? = null,
        offsetMs: Long = 0,
    ) = PlexItem(
        ratingKey = key, kind = kind, title = title, titleSort = null, year = 2024, summary = null,
        thumb = "/poster/$key", art = "/art/$key", durationMs = 116 * 60_000L, addedAt = NOW - 48 * HOUR,
        sectionKey = "1", parentRatingKey = null, grandparentRatingKey = show?.let { "g$key" }, parentTitle = null,
        grandparentTitle = show, grandparentThumb = show?.let { "/poster/$key" }, grandparentArt = show?.let { "/art/$key" },
        index = if (show != null) 4 else null, parentIndex = if (show != null) 2 else null, leafCount = null,
        childCount = null, resolution = null, viewOffsetMs = offsetMs, viewCount = 0,
        lastViewedAt = when (key) {
            "101" -> NOW - 2 * HOUR
            "202" -> NOW - 4 * HOUR
            else -> NOW - 50 * HOUR
        },
        viewedLeafCount = null,
    )
}
