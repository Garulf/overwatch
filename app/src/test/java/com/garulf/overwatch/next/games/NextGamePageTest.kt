package com.garulf.overwatch.next.games

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.GameLibrary
import com.garulf.overwatch.games.NativeGame
import com.garulf.overwatch.games.StreamTarget
import com.garulf.overwatch.games.play.GameLauncher
import com.garulf.overwatch.games.play.PackageCheck
import com.garulf.overwatch.games.ui.AndroidGameViewModel
import com.garulf.overwatch.games.ui.FakeDefaults
import com.garulf.overwatch.games.ui.FakeHost
import com.garulf.overwatch.games.ui.FakeSteam
import com.garulf.overwatch.games.ui.GameViewModel
import com.garulf.overwatch.games.ui.LocalTileOptions
import com.garulf.overwatch.games.ui.PROPERTIES_CLOSE_TAG
import com.garulf.overwatch.games.ui.RecordingStarter
import com.garulf.overwatch.games.ui.STEAM_ART_FIELD_TAG
import com.garulf.overwatch.games.ui.TileItem
import com.garulf.overwatch.games.ui.TileOptions
import com.garulf.overwatch.games.ui.awake
import com.garulf.overwatch.games.ui.portalGame
import com.garulf.overwatch.games.ui.tf2
import com.garulf.overwatch.games.ui.tf2App
import com.garulf.overwatch.games.ui.tf2Running
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.next.details.MORE_KEY
import com.garulf.overwatch.next.details.PANEL_KEY
import com.garulf.overwatch.next.details.PLAY_KEY
import com.garulf.overwatch.next.details.nextPillTag
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.ui.nextCardTag
import com.garulf.overwatch.plex.ui.useRemoteInput
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.steam.SteamStoreInfo
import com.garulf.overwatch.steam.SteamTagWeight
import com.garulf.overwatch.steam.itemKey
import com.garulf.overwatch.ui.theme.OverwatchTheme
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextGamePageTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val opened = mutableListOf<Page>()
    private val options = TileOptions()
    private var model: ViewModel? = null

    @Before
    fun remote() = compose.activity.useRemoteInput()

    @After
    fun clear() = compose.runOnUiThread { model?.viewModelScope?.cancel() ?: Unit }

    @Test
    fun aSleepingPcIsWokenByPlay() {
        val host = FakeHost(HostState.Asleep)
        game(host)
        pill(PLAY_KEY).assertIsFocused()
        text("Wake & play").assertExists()
        text("testhost · Asleep").assertExists()
        press(Key.DirectionCenter)
        assertEquals(1, host.wakeCalls)
    }

    @Test
    fun stoppingAsksFirstAndReturnsToPlay() {
        val host = FakeHost(tf2Running)
        game(host)
        text("Resume").assertExists()
        press(Key.DirectionRight)
        pill(STOP_KEY).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(0, host.stopCalls)
        text("Confirm").performClick()
        settle()
        assertEquals(1, host.stopCalls)
        pill(STOP_KEY).assertDoesNotExist()
        pill(PLAY_KEY).assertIsFocused()
    }

    @Test
    fun aGameThatCannotStreamSaysWhyInsteadOfOfferingPlay() {
        game(FakeHost(awake, initialApps = emptyList()), packages = PackageCheck { false })
        pill(PLAY_KEY).assertDoesNotExist()
        pill(PANEL_KEY).assertIsFocused()
        text("Install it on testhost to stream it here.").assertExists()
    }

    @Test
    fun similarGamesAreARowBelow() {
        val steam = FakeSteam(listOf(tf2, portalGame))
        val tags = listOf(SteamTagWeight(1, 100))
        steam.infos.value = listOf(440, 620).associateWith { SteamStoreInfo(it, "About $it", listOf("Valve"), tags = tags) }
        game(FakeHost(awake), steam)
        text("About 440").assertExists()
        press(Key.DirectionDown)
        compose.onNodeWithTag(nextCardTag("similar", portalGame.itemKey)).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf<Page>(Page.Game("steam:620")), opened)
    }

    @Test
    fun propertiesOpenFromMoreAndReturnThere() {
        game(FakeHost(awake))
        pill(MORE_KEY).performClick()
        settle()
        text("Properties").performClick()
        settle()
        compose.onNodeWithTag(PROPERTIES_CLOSE_TAG).assertIsFocused().performClick()
        settle()
        compose.onNodeWithTag(PROPERTIES_CLOSE_TAG).assertDoesNotExist()
        pill(MORE_KEY).assertIsFocused()
    }

    @Test
    fun aHostAppTakesASteamIdForItsArt() {
        val desktop = HostApp("42", "Desktop", false)
        game(FakeHost(awake, initialApps = listOf(tf2App, desktop)), key = "hostapp:desktop")
        pill(MORE_KEY).performClick()
        settle()
        text("Properties").performClick()
        settle()
        compose.onNodeWithTag(STEAM_ART_FIELD_TAG).performTextReplacement("portal")
        text("Save app ID").performClick()
        settle()
        text("Use digits only, for example 1145360.").assertExists()
    }

    @Test
    fun anAndroidGamePlaysAndChangesItsArtwork() {
        val installed = NativeGame(LaunchableApp("local.arcade", "Main", "Arcade Runner", true, isGame = true))
        val launched = mutableListOf<String>()
        val page = AndroidGameViewModel("local.arcade", flowOf(listOf(installed))) { launched += it.packageName; LaunchResult.Started }
        show(page) { images, scenes -> NextAndroidGamePage(page, images, scenes) { opened += it } }
        pill(PLAY_KEY).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("local.arcade"), launched)
        pill(MORE_KEY).performClick()
        settle()
        text("Change artwork").performClick()
        settle()
        assertEquals(TileItem(installed), options.item)
        assertTrue(options.editing)
    }

    @Test
    fun theDetailsPanelKeepsToFiveLines() {
        val now = Instant.parse("2026-12-09T18:00:00Z")
        val info = SteamStoreInfo(440, developers = listOf("Valve"), publishers = listOf("Valve"), franchises = listOf("Team Fortress"))
        val entry = GameEntry("steam:440", "Team Fortress 2", tf2, hostApp = null, StreamTarget.None)
        val panel = gamePanel(info, entry, LaunchStat("owner", "steam:440", now.toEpochMilli(), 12), now, ZoneOffset.UTC)
        assertEquals(
            listOf(
                "Developer" to "Valve", "Franchise" to "Team Fortress",
                "Last two weeks" to "3.6 hours", "Started from this TV" to "12 times, last today",
            ),
            panel?.groups,
        )
    }

    private fun game(
        host: FakeHost,
        steam: FakeSteam = FakeSteam(listOf(tf2)),
        key: String = "steam:440",
        packages: PackageCheck = PackageCheck { true },
    ) {
        val launcher = GameLauncher(host, RecordingStarter(), recorder = { _, _, _ -> }, findGame = { _, _ -> null }, clock = { Instant.EPOCH })
        val page = GameViewModel(
            key, ProfileId("owner"), GameLibrary(steam, host, Dispatchers.Unconfined), host, FakeDefaults(), launcher, packages,
            compute = Dispatchers.Unconfined,
        )
        show(page) { images, scenes -> NextGamePage(page, images, scenes) { opened += it } }
    }

    private fun show(viewModel: ViewModel, page: @Composable (ImageLoader, NextSceneLoader) -> Unit) {
        model = viewModel
        val images = ImageLoader.Builder(compose.activity).build()
        val scenes = NextSceneLoader(compose.activity, images, Dispatchers.Unconfined)
        compose.setContent {
            OverwatchTheme { CompositionLocalProvider(LocalTileOptions provides options) { page(images, scenes) } }
        }
        settle()
    }

    private fun pill(key: String) = compose.onNodeWithTag(nextPillTag(key))

    private fun text(value: String) = compose.onNodeWithText(value)

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    private fun settle() = repeat(6) {
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
    }
}
