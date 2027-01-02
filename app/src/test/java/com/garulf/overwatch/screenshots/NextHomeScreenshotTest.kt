package com.garulf.overwatch.screenshots

import android.app.Application
import android.content.Context
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.steamEntry
import com.garulf.overwatch.home.HomeViewModel
import com.garulf.overwatch.home.NetworkKind
import com.garulf.overwatch.home.themes.MOVIE_THEMES
import com.garulf.overwatch.home.themes.RowSubject
import com.garulf.overwatch.home.themes.ThemedRow
import com.garulf.overwatch.home.themes.ThemedRows
import com.garulf.overwatch.next.home.HomeLive
import com.garulf.overwatch.next.home.NextHomeScreen
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.plex.PlexDetail
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexRating
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.plex.RatingSource
import com.garulf.overwatch.plex.live.FakeLiveSource
import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.LiveFavorites
import com.garulf.overwatch.plex.live.LiveGuide
import com.garulf.overwatch.plex.live.LiveHistory
import com.garulf.overwatch.plex.live.LiveHomeViewModel
import com.garulf.overwatch.plex.live.LiveOrigin
import com.garulf.overwatch.plex.live.Programme
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.ui.LocalDisplay
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.weather.CurrentWeather
import com.garulf.overwatch.weather.Forecast
import com.garulf.overwatch.weather.WeatherState
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val HOUR = 3_600_000L
private val NOW = System.currentTimeMillis()

/** Renders the Next interface's Home at the TV's 1920x1080 with code-drawn art. Writes PNGs only; it asserts nothing. */
@OptIn(ExperimentalTestApi::class)
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextHomeScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val apps = listOf("crossy" to "Crossy Road", "netflix" to "Netflix", "moonlight" to "Moonlight")
        .map { (id, label) -> LaunchableApp("pkg.$id", "$id.Main", label, isLeanback = true) }

    private val quietShips = film("401", "Quiet Ships").copy(
        year = 2019,
        resolution = "1080",
        addedAt = NOW - 26 * HOUR,
        summary = "A linguist is asked to talk to visitors who answer only in shapes, and finds that the answers " +
            "change the questions she thought she was asking.",
    )
    private val dune = film("403", "The Desert Planet").copy(year = 2021, addedAt = NOW - 20 * 24 * HOUR)
    private val started = film("101", "Arrival").copy(viewOffsetMs = 40 * 60_000L, lastViewedAt = NOW - 2 * HOUR, year = 2016)
    private val pilot = film("202", "Pilot").copy(
        kind = PlexKind.EPISODE,
        grandparentRatingKey = "s2",
        grandparentTitle = "Severance",
        grandparentArt = "/art/202",
        parentIndex = 2,
        index = 4,
        viewOffsetMs = 10 * 60_000L,
        lastViewedAt = NOW - 4 * HOUR,
    )
    private val video = YouTubeVideo("v0000000001", ChannelId("UC0000000000000000000001"), "Test Channel One", "Building a quiet keyboard", NOW - HOUR)

    private val channelNames = listOf("Retro Movies", "Test News", "Cooking All Day", "Space and Science")
    private val channelColors = listOf(0xFF8A6A3C, 0xFF4FB8D8, 0xFF2E6E5A, 0xFF3C4F7A).map { it.toInt() }

    private fun homeLive(): HomeLive {
        val channels = channelNames.mapIndexed { i, name ->
            LiveChannel(LiveOrigin.FREE, "$i", "/$i.m3u8", name, logo = "https://example.test/logo-$i.png")
        }
        val schedule = channels.withIndex().associate { (i, channel) ->
            val start = NOW - (i + 1) * HOUR / 6
            channel.id to listOf(
                Programme(
                    "Part 1", "An Evening With ${channelNames[i]}", "The programme looks back at the week and meets three guests.",
                    start, start + HOUR, "https://example.test/live-$i.jpg".takeIf { i != 1 },
                ),
            )
        }
        val store = compose.activity.getSharedPreferences("home_live_pictures", Context.MODE_PRIVATE)
        val guide = LiveGuide(listOf(FakeLiveSource(lineup = channels, schedule = schedule)))
        val model = LiveHomeViewModel(guide, LiveFavorites(store, OWNER_PROFILE), LiveHistory(store, OWNER_PROFILE), MutableStateFlow(true))
        runBlocking { withTimeoutOrNull(200) { model.keepFresh() } }
        return HomeLive(model, watch = { _, _ -> })
    }

    private val art = FakeArtBook(
        covers = channelNames.indices.associate { "https://example.test/live-$it.jpg" to FakeArt(channelColors[it], "", colorBottom = 0xFF1C2430.toInt()) } +
            channelNames.indices.associate { "https://example.test/logo-$it.png" to FakeArt(0, channelNames[it].substringBefore(' ')) },
        youtube = mapOf(video.videoId to FakeArt(0xFF3C6E8F.toInt(), "KEYBOARD")),
        steam = mapOf(
            SteamArt(620, SteamArtKind.HEADER) to FakeArt(0xFF2B6E9E.toInt(), "PORTAL 2"),
            SteamArt(620, SteamArtKind.CAPSULE_WIDE) to FakeArt(0xFF2B6E9E.toInt(), "PORTAL 2"),
            SteamArt(620, SteamArtKind.HERO) to FakeArt(0xFF2B6E9E.toInt(), ""),
            SteamArt(620, SteamArtKind.LOGO) to FakeArt(0x00000000, "PORTAL 2"),
        ),
        banners = mapOf("pkg.crossy" to FakeArt(0xFF4FB8D8.toInt(), "CROSSY ROAD")),
        icons = mapOf(
            "pkg.crossy" to FakeArt(0xFFE85B3A.toInt(), "CR"),
            "pkg.netflix" to FakeArt(0xFFB20710.toInt(), "N"),
            "pkg.moonlight" to FakeArt(0xFF4A5560.toInt(), "ML"),
        ),
        plex = mapOf(
            "/art/401" to FakeArt(0xFF9DB4C8.toInt(), "", colorBottom = 0xFF2A3F6E.toInt()),
            "/logo/401" to FakeArt(0x00000000, "QUIET SHIPS"),
            "/art/403" to FakeArt(0xFFE8B04A.toInt(), "", colorBottom = 0xFF7A2E1C.toInt()),
            "/art/101" to FakeArt(0xFF7FA08C.toInt(), "Arrival", colorBottom = 0xFF20352C.toInt()),
            "/art/202" to FakeArt(0xFF2F5D50.toInt(), "Severance"),
        ),
    )

    @Test
    fun hero() {
        render(watching = listOf(quietShips.copy(lastViewedAt = NOW - HOUR, viewOffsetMs = 10 * 60_000L)))
        capture("next-home-hero")
    }

    @Test
    fun featuredRow() {
        render(featured = true)
        press(Key.DirectionRight)
        capture("next-home-featured")
    }

    @Test
    fun heroWithoutALogo() {
        render(watching = listOf(dune.copy(lastViewedAt = NOW - HOUR, viewOffsetMs = 10 * 60_000L, summary = "A noble family takes over a desert planet.")))
        capture("next-home-hero-title")
    }

    @Test
    fun heroWithAGame() {
        render(watching = emptyList())
        capture("next-home-hero-game")
    }

    @Test
    fun rows() {
        render()
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        capture("next-home-rows")
    }

    @Test
    fun recentRow() {
        render()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        capture("next-home-recent")
    }

    @Test
    fun appsRow() {
        render()
        press(Key.DirectionDown, times = 5)
        press(Key.DirectionRight)
        capture("next-home-apps")
    }

    @Test
    fun themedRow() {
        render(themed = themedRows())
        press(Key.DirectionDown, times = 4)
        press(Key.DirectionRight)
        capture("next-home-themed")
    }

    @Test
    fun liveRow() {
        render(live = homeLive())
        press(Key.DirectionDown, times = 3)
        press(Key.DirectionRight)
        capture("next-home-live")
    }

    @Test
    fun heroWithALiveChannel() {
        render(recent = emptyList(), watching = emptyList(), unwatched = emptyList(), appsOnly = true, live = homeLive())
        capture("next-home-hero-live")
    }

    private fun themedRows() = ThemedRows(
        viewer = flowOf(PlexViewer(OWNER_PROFILE, "test", null, true)),
        builtInPlayer = flowOf(true),
        choose = { _, _ -> listOf(ThemedRow(RowSubject.Theme(MOVIE_THEMES.first()), listOf(started, dune, quietShips))) },
        all = { _, _, _ -> null },
        play = { _, _ -> false },
        library = { emptyList() },
        mayBeStreaming = { false },
    )

    @Test
    fun topBar() {
        render()
        press(Key.DirectionUp)
        press(Key.DirectionRight)
        capture("next-home-bar")
    }

    @Test
    fun moreMenu() {
        render()
        press(Key.DirectionUp)
        press(Key.DirectionRight, times = 4)
        press(Key.DirectionCenter)
        capture("next-home-more")
    }

    @Test
    fun withoutSlides() {
        render(recent = emptyList(), watching = emptyList(), unwatched = emptyList(), appsOnly = true)
        capture("next-home-no-hero")
    }

    @Test
    fun lowEffects() {
        render(lowEffects = true)
        capture("next-home-low-effects")
    }

    private fun render(
        recent: List<PlexItem> = listOf(quietShips),
        watching: List<PlexItem> = listOf(started, pilot),
        unwatched: List<PlexItem> = listOf(dune),
        lowEffects: Boolean = false,
        themed: ThemedRows? = null,
        appsOnly: Boolean = false,
        featured: Boolean = false,
        live: HomeLive? = null,
    ) {
        leaveTouchMode()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val imageLoader = fakeImageLoader(context, art)
        val sceneLoader = NextSceneLoader(context, imageLoader, worker = Dispatchers.Unconfined)
        val viewModel = viewModel(recent, watching, unwatched, lowEffects, themed, appsOnly, liveRow = live != null)
        compose.setContent {
            OverwatchTheme {
                CompositionLocalProvider(LocalDisplay provides DisplaySettings(featuredRow = featured)) {
                    modes.Page {
                        NextHomeScreen(
                            viewModel = viewModel,
                            network = MutableStateFlow(NetworkKind.WIFI),
                            imageLoader = imageLoader,
                            sceneLoader = sceneLoader,
                            overlayOpen = false,
                            onShellEvent = {},
                            profile = OWNER_SEED,
                            onOpenProfiles = {},
                            noticeCount = 2,
                            live = live,
                        )
                    }
                }
            }
        }
        settle()
    }

    private fun viewModel(
        recent: List<PlexItem>,
        watching: List<PlexItem>,
        unwatched: List<PlexItem>,
        lowEffects: Boolean,
        themed: ThemedRows?,
        appsOnly: Boolean,
        liveRow: Boolean,
    ) = HomeViewModel(
        liveRow = flowOf(liveRow),
        themed = themed,
        apps = MutableStateFlow(apps),
        launchStats = flowOf(
            apps.mapIndexed { index, app -> LaunchStat("owner", app.itemKey, NOW - (index + 1) * HOUR, 3) } +
                LaunchStat("owner", "youtube:${video.videoId}", video.publishedAt, 1),
        ),
        appPrefs = flowOf(emptyList()),
        weather = MutableStateFlow(
            WeatherState(
                GeoLocation("Chicago", "Illinois", "United States", 41.88, -87.63),
                Forecast(NOW, 41.88, -87.63, TemperatureUnit.CELSIUS, 0, CurrentWeather(6.0, 3, isDay = true), emptyList(), emptyList()),
                TemperatureUnit.CELSIUS,
            ),
        ),
        lowEffects = flowOf(lowEffects),
        launchApp = { LaunchResult.Started },
        refreshWeather = {},
        continueWatching = flowOf(watching),
        games = flowOf(listOf(steamEntry(620, "Portal 2", lastPlayedAt = NOW - HOUR / 6, twoWeeksMin = 216)).filterNot { appsOnly }),
        videos = flowOf(listOf(video).filterNot { appsOnly }),
        now = { NOW },
        computeDispatcher = Dispatchers.Unconfined,
        recent = flowOf(recent),
        unwatched = flowOf(unwatched),
        bandTick = flowOf(Unit),
        loadDetail = ::detail,
    )

    private fun detail(item: PlexItem) = PlexDetail(
        item = item,
        partId = null,
        streams = emptyList(),
        versionCount = 1,
        onDeck = null,
        clearLogo = "/logo/401".takeIf { item.ratingKey == "401" },
        rich = PlexRichDetail(ratings = listOf(PlexRating(RatingSource.IMDB, critic = false, value = 7.5)), audio = "English (EAC3 5.1)"),
    )

    private fun film(key: String, title: String) =
        plexItem(key).copy(title = title, art = "/art/$key", thumb = "/art/$key", durationMs = 127 * 60_000L)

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
