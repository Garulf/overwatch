package com.garulf.overwatch.next.section

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.apps.ui.AppsViewModel
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.GameLibrary
import com.garulf.overwatch.games.NativeGame
import com.garulf.overwatch.games.play.GameLauncher
import com.garulf.overwatch.games.ui.FakeHost
import com.garulf.overwatch.games.ui.FakeSteam
import com.garulf.overwatch.games.ui.GamesViewModel
import com.garulf.overwatch.games.ui.RecordingStarter
import com.garulf.overwatch.games.ui.SIGNED_OUT_GAMES
import com.garulf.overwatch.games.ui.tf2
import com.garulf.overwatch.games.ui.portalGame
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.next.apps.NextAppsScreen
import com.garulf.overwatch.next.games.NextGamesScreen
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.ui.nextRailTag
import com.garulf.overwatch.next.youtube.NextYouTubeScreen
import com.garulf.overwatch.plex.ui.useRemoteInput
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.steam.SteamStatus
import com.garulf.overwatch.steam.itemKey
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeStatus
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.play.VideoLauncher
import com.garulf.overwatch.youtube.play.VideoStart
import com.garulf.overwatch.youtube.ui.ADD_CHANNELS_COPY
import com.garulf.overwatch.youtube.ui.FakeYouTube
import com.garulf.overwatch.youtube.ui.YouTubeViewModel
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private val OWNER = ProfileId("owner")
private val NOW = Instant.parse("2026-12-09T18:00:00Z")

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextSectionsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val local = NativeGame(LaunchableApp("local.arcade", "Main", "Arcade Runner", true, isGame = true))
    private val opened = mutableListOf<Page>()
    private var model: ViewModel? = null

    @Before
    fun remote() = compose.activity.useRemoteInput()

    @After
    fun clear() = compose.runOnUiThread { model?.viewModelScope?.cancel() ?: Unit }

    @Test
    fun choosingAGamesFilterMovesFocusToItsFirstGame() {
        games(FakeSteam(listOf(tf2, portalGame)), FakeHost(HostState.Asleep))
        card(portalGame.itemKey).requestFocus()
        openMenu("browse")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        card(local.key).assertIsFocused()
        compose.onNodeWithText("1 game").assertExists()
        press(Key.DirectionCenter)
        assertEquals(listOf<Page>(Page.AndroidGame("local.arcade")), opened)
    }

    @Test
    fun menuGoesToTheRailAndBack() {
        games(FakeSteam(listOf(tf2, portalGame)), FakeHost(HostState.Asleep))
        card(portalGame.itemKey).requestFocus()
        press(Key.Menu)
        rail(MenuItem.GAMES.name).assertIsFocused()
        press(Key.Menu)
        card(portalGame.itemKey).assertIsFocused()
    }

    @Test
    fun wakingThePcLeavesTheRail() {
        val host = FakeHost(HostState.Asleep, canWakeNow = true)
        games(FakeSteam(listOf(tf2, portalGame)), host)
        press(Key.DirectionLeft)
        rail("wake").requestFocus()
        press(Key.DirectionCenter)
        rail("wake").assertDoesNotExist()
        compose.onNode(isFocused()).assertExists()
    }

    @Test
    fun gamesWithoutSteamOrAPcOfferToSetUpSteam() {
        games(FakeSteam(null, SteamStatus.NotSetUp), FakeHost(HostState.NotSetUp, hostConfig = null, initialApps = null), installed = emptyList())
        compose.onNodeWithText(SIGNED_OUT_GAMES).assertExists()
        compose.onNodeWithTag(SECTION_SETUP_TAG).assertIsFocused()
        press(Key.DirectionLeft)
        rail(MenuItem.GAMES.name).assertIsFocused()
    }

    @Test
    fun sortingAppsStartsAgainAtTheTop() {
        apps()
        card("pkg.a").assertIsFocused()
        press(Key.DirectionRight)
        card("pkg.b").assertIsFocused()
        openMenu("sort")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        card("pkg.c").assertIsFocused()
        openMenu("sort")
        press(Key.DirectionCenter)
        card("pkg.c").assertIsFocused()
    }

    @Test
    fun anUnsetYouTubeStillLetsYouBrowseElsewhere() {
        youtube(FakeYouTube(emptyList(), YouTubeStatus.NotSetUp, channelCount = 0))
        compose.onNodeWithText(ADD_CHANNELS_COPY).assertExists()
        compose.onNodeWithTag(SECTION_SETUP_TAG).assertIsFocused()
        openMenu("browse")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        compose.onNodeWithText(ADD_CHANNELS_COPY).assertDoesNotExist()
        press(Key.DirectionLeft)
        rail("browse").assertIsFocused()
    }

    @Test
    fun filteringVideosKeepsToTheirSection() {
        val old = video("v0000000002", ageDays = 20)
        val fresh = video("v0000000001", ageDays = 1)
        youtube(FakeYouTube(listOf(fresh, old)))
        compose.onNodeWithText("2 videos").assertExists()
        press(Key.DirectionRight)
        card("youtube:v0000000002").assertIsFocused()
        openMenu("filter")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        card("youtube:v0000000001").assertIsFocused()
        compose.onNodeWithText("1 video").assertExists()
    }

    private fun video(id: String, ageDays: Long) =
        YouTubeVideo(id, ChannelId("UC0000000000000000000001"), "Test Channel", "Video $id", NOW.minusSeconds(ageDays * 86_400).toEpochMilli())

    private fun games(steam: FakeSteam, host: FakeHost, installed: List<NativeGame> = listOf(local)) {
        val launcher = GameLauncher(host, RecordingStarter(), recorder = { _, _, _ -> }, findGame = { _, _ -> null }, clock = { NOW })
        val games = GamesViewModel(
            OWNER, GameLibrary(steam, host, Dispatchers.Unconfined), steam, host, launcher,
            workDispatcher = Dispatchers.Unconfined, installed = flowOf(installed),
        )
        show(games) { images, scenes -> NextGamesScreen(games, images, scenes, overlayOpen = false, {}, { opened += it }, {}) }
    }

    private fun apps() {
        val order = MutableStateFlow(AppOrder.A_TO_Z)
        val apps = AppsViewModel(
            apps = flowOf(listOf("a", "b", "c").map { LaunchableApp("pkg.$it", "Main", "App $it", isLeanback = true) }),
            launchStats = flowOf(listOf(LaunchStat(OWNER.value, "app:pkg.c", launchCount = 9, lastLaunchedAt = 1))),
            appPrefs = flowOf(emptyList()),
            storedOrder = order,
            saveOrder = { order.value = it },
            savePrefs = {},
            launchApp = { LaunchResult.Started },
            profileId = OWNER.value,
        )
        show(apps) { images, scenes -> NextAppsScreen(apps, images, scenes, overlayOpen = false) {} }
    }

    private fun youtube(library: FakeYouTube) {
        val launcher = VideoLauncher({ VideoStart.APP }, { _, _, _ -> }, { NOW })
        val videos = YouTubeViewModel(OWNER, library, launcher, { NOW }, { ZoneOffset.UTC }, Dispatchers.Unconfined)
        show(videos) { images, scenes -> NextYouTubeScreen(videos, images, scenes, overlayOpen = false, {}, {}) }
    }

    private fun show(viewModel: ViewModel, screen: @Composable (ImageLoader, NextSceneLoader) -> Unit) {
        model = viewModel
        val images = ImageLoader.Builder(compose.activity).build()
        val scenes = NextSceneLoader(compose.activity, images, worker = Dispatchers.Unconfined)
        compose.setContent { OverwatchTheme { screen(images, scenes) } }
        settle()
    }

    private fun card(key: String): SemanticsNodeInteraction = compose.onNodeWithTag(sectionCardTag(key))

    private fun rail(key: String): SemanticsNodeInteraction = compose.onNodeWithTag(nextRailTag(key))

    private fun openMenu(row: String) {
        rail(row).requestFocus()
        settle()
        press(Key.DirectionCenter)
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        settle()
    }

    private fun settle() = repeat(4) {
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
    }
}
