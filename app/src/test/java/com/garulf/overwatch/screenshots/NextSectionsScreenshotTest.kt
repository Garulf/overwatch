package com.garulf.overwatch.screenshots

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.apps.ui.AppsViewModel
import com.garulf.overwatch.games.GameLibrary
import com.garulf.overwatch.games.play.GameLauncher
import com.garulf.overwatch.games.ui.FakeHost
import com.garulf.overwatch.games.ui.FakeSteam
import com.garulf.overwatch.games.ui.GamesViewModel
import com.garulf.overwatch.games.ui.RecordingStarter
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.music.FakeMusicLibrary
import com.garulf.overwatch.music.MusicKind
import com.garulf.overwatch.music.MusicPicture
import com.garulf.overwatch.music.MusicSession
import com.garulf.overwatch.music.MusicShelf
import com.garulf.overwatch.music.MusicStarter
import com.garulf.overwatch.music.MusicViewModel
import com.garulf.overwatch.music.musicItem
import com.garulf.overwatch.next.apps.NextAppsScreen
import com.garulf.overwatch.next.games.NextGamesScreen
import com.garulf.overwatch.next.music.NextMusicScreen
import com.garulf.overwatch.next.section.SectionShell
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.youtube.NextYouTubeScreen
import com.garulf.overwatch.plex.ui.useRemoteInput
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeStatus
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.play.VideoLauncher
import com.garulf.overwatch.youtube.play.VideoStart
import com.garulf.overwatch.youtube.ui.FakeYouTube
import com.garulf.overwatch.youtube.ui.YouTubeViewModel
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val DAY = 86_400_000L
private const val LOAD_MS = 300L
private const val COVER = "http://covers.test/"

@OptIn(ExperimentalTestApi::class)
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextSectionsScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val now = Instant.now()
    private val owner = ProfileId("owner")
    private val palette = listOf(0xFF4A6B8C, 0xFF8A6A3C, 0xFF2E6E5A, 0xFFC9A227, 0xFF7A3C4F, 0xFF3C4F7A, 0xFF5C4A8C, 0xFF6B5A44)
        .map { it.toInt() }
    private val games = listOf(
        "Alien Isolation", "Balatro", "Control", "Deep Rock Galactic", "Dishonored", "Elden Ring", "Hades", "Hollow Knight",
        "Outer Wilds", "Portal 2", "Prey", "Terraria",
    ).mapIndexed { i, name -> SteamGame(100 + i, name, 600 + i * 50, 0, now.toEpochMilli() - i * DAY) }
    private val apps = listOf("Moonlight", "Netflix", "Play Store", "Plex", "Settings", "Termux", "YouTube", "YouTube Music", "Zed", "Zoo")
        .mapIndexed { i, name -> LaunchableApp("pkg.$i", "Main", name, isLeanback = true) }
    private val videos = listOf(
        "Building a quiet mechanical keyboard from scratch, and why it took three years", "A walk through the new office",
        "Restoring a 1989 handheld", "How a lighthouse lens works", "Small studio tour",
    ).mapIndexed { i, title -> YouTubeVideo("v000000000$i", ChannelId("UC000000000000000000000$i"), "Test Channel $i", title, now.toEpochMilli() - i * DAY) }

    private val art = FakeArtBook(
        steam = games.flatMap { game ->
            val color = palette[game.appId % palette.size]
            listOf(
                SteamArt(game.appId, SteamArtKind.CAPSULE) to FakeArt(color, game.name.uppercase()),
                SteamArt(game.appId, SteamArtKind.HERO) to FakeArt(color, ""),
                SteamArt(game.appId, SteamArtKind.LOGO) to FakeArt(0x00000000, game.name.uppercase()),
            )
        }.toMap(),
        banners = apps.withIndex().associate { (i, app) -> app.packageName to FakeArt(palette[i % palette.size], app.label.uppercase()) },
        covers = (0..8).associate { "$COVER$it" to FakeArt(palette[it % palette.size], "ALBUM $it") },
        youtube = videos.withIndex().associate { (i, video) -> video.videoId to FakeArt(palette[i % palette.size], "VIDEO $i") },
    )

    @Before
    fun remote() = compose.activity.useRemoteInput()

    @Test
    fun games() {
        val host = FakeHost(HostState.Asleep, canWakeNow = true)
        val steam = FakeSteam(games)
        val launcher = GameLauncher(host, RecordingStarter(), recorder = { _, _, _ -> }, findGame = { _, _ -> null }, clock = { now })
        val model = GamesViewModel(owner, GameLibrary(steam, host), steam, host, launcher, workDispatcher = Dispatchers.Unconfined)
        show { images, scenes -> NextGamesScreen(model, images, scenes, overlayOpen = false, {}, {}, {}) }
        press(Key.DirectionRight)
        capture("next-games")
        repeat(2) { press(Key.DirectionLeft) }
        capture("next-games-rail")
    }

    @Test
    fun apps() {
        val order = MutableStateFlow(AppOrder.A_TO_Z)
        val model = AppsViewModel(
            apps = flowOf(apps),
            launchStats = flowOf(emptyList()),
            appPrefs = flowOf(emptyList()),
            storedOrder = order,
            saveOrder = {},
            savePrefs = {},
            launchApp = { LaunchResult.Started },
            profileId = owner.value,
        )
        show { images, scenes -> NextAppsScreen(model, images, scenes, overlayOpen = false) {} }
        press(Key.DirectionRight)
        capture("next-apps")
    }

    @Test
    fun youtube() {
        youtube(FakeYouTube(videos))
        capture("next-youtube")
    }

    @Test
    fun music() {
        val names = listOf("Night Drive", "Paper Boats", "Salt and Light", "The Long Way Home", "Harbour", "Low Season", "Glasshouse", "Second Summer", "Tidelines")
        val albums = names.mapIndexed { i, name -> musicItem(MusicKind.ALBUM, "$i", name, "Test Artist $i", MusicPicture("$COVER$i", sized = false)) }
        val songs = (1..9).map { musicItem(MusicKind.SONG, "s$it", "Track number $it", "Test Artist 1", number = it) }
        val library = FakeMusicLibrary(mapOf(MusicShelf.ALBUMS.name to albums, albums[1].uri to songs))
        val session = MutableStateFlow<MusicSession?>(MusicSession(library, "http://10.0.0.5:8095/", "tv", openApp = true))
        val model = MusicViewModel(session, MusicStarter({ true }), { null }, { null })
        show { images, scenes -> NextMusicScreen(model, images, SectionShell(overlayOpen = false, onEvent = {}, scenes), canOpenApp = true) }
        press(Key.DirectionRight)
        capture("next-music")
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        capture("next-music-album")
        press(Key.DirectionLeft)
        capture("next-music-rail")
    }

    @Test
    fun youtubeNotSetUp() {
        youtube(FakeYouTube(emptyList(), YouTubeStatus.NotSetUp, channelCount = 0))
        capture("next-youtube-not-set-up")
    }

    private fun youtube(library: FakeYouTube) {
        val launcher = VideoLauncher({ VideoStart.APP }, { _, _, _ -> }, { now })
        val model = YouTubeViewModel(owner, library, launcher, { now }, { ZoneOffset.UTC }, Dispatchers.Unconfined)
        show { images, scenes -> NextYouTubeScreen(model, images, scenes, overlayOpen = false, {}, {}) }
    }

    private fun show(screen: @Composable (ImageLoader, NextSceneLoader) -> Unit) {
        val images = fakeImageLoader(compose.activity, art)
        val scenes = NextSceneLoader(compose.activity, images, worker = Dispatchers.Unconfined)
        compose.setContent { OverwatchTheme { modes.Page { screen(images, scenes) } } }
        settle()
        Thread.sleep(LOAD_MS)
        settle()
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        settle()
    }

    private fun settle() = repeat(6) {
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
    }

    private val modes = BothModes(settle = ::settle) { name ->
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    private fun capture(name: String) = modes.capture(name)
}
