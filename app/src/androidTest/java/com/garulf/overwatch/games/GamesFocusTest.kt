package com.garulf.overwatch.games

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.platform.app.InstrumentationRegistry
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.games.play.GameIntentStarter
import com.garulf.overwatch.games.play.GameLauncher
import com.garulf.overwatch.games.play.LaunchIntent
import com.garulf.overwatch.games.ui.GamesScreen
import com.garulf.overwatch.games.ui.GamesViewModel
import com.garulf.overwatch.games.ui.SET_UP_STEAM_LABEL
import com.garulf.overwatch.games.ui.WAKE_PC_TAG
import com.garulf.overwatch.games.ui.gameTag
import com.garulf.overwatch.gamestream.GameHost
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.steam.SteamAssets
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.steam.SteamLibrary
import com.garulf.overwatch.steam.SteamStatus
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class GamesFocusTest {
    @get:Rule
    val rule = createComposeRule()

    private class FakeSteam(private val owned: List<SteamGame>?, initial: SteamStatus) : SteamLibrary {
        private val current = MutableStateFlow(initial)
        override fun status(profile: ProfileId): Flow<SteamStatus> = current
        override fun games(profile: ProfileId): Flow<List<SteamGame>?> = flowOf(owned)
        override fun assets(appId: Int): Flow<SteamAssets?> = flowOf(null)
        override suspend fun assetsNow(appId: Int): SteamAssets? = null
        override suspend fun refresh(profile: ProfileId, maxAgeMs: Long): SteamStatus = current.value
    }

    private class FakeHost(listed: List<HostApp>?, initial: HostState = HostState.NotSetUp, wakeable: Boolean = false) : GameHost {
        var wakeCalls = 0
        override val config: StateFlow<GameHostConfig?> = MutableStateFlow(null)
        val hostState = MutableStateFlow(initial)
        override val state: StateFlow<HostState> = hostState
        override val apps: Flow<List<HostApp>?> = flowOf(listed)
        override val canWake: StateFlow<Boolean> = MutableStateFlow(wakeable)
        override suspend fun check(): HostState = state.value
        override suspend fun refreshApps(maxAgeMs: Long) = Unit
        override suspend fun wakeAndWait(timeoutMs: Long, pollMs: Long) = false
        override suspend fun wakeOnly(): Boolean {
            wakeCalls++
            hostState.value = HostState.Waking
            return true
        }
        override fun startPolling(owner: Any) = Unit
        override fun stopPolling(owner: Any) = Unit
        override suspend fun forgetApps() = Unit
        override suspend fun appArt(hostId: String, appId: String): ByteArray? = null
    }

    private val games = (1..16).map { SteamGame(it, "Game %02d".format(it), playtimeForeverMin = 0, playtime2WeeksMin = 0, lastPlayedAt = null) }
    private var menuOpened = 0
    private var setUpTapped = 0
    private val opened = mutableListOf<Page>()
    private var openPage by mutableStateOf<Page?>(null)
    private val contentFocus = FocusRequester()

    private var host = FakeHost(listed = emptyList())

    private fun asleepHost() {
        host = FakeHost(listed = emptyList(), initial = HostState.Asleep, wakeable = true)
    }

    private fun viewModel(owned: List<SteamGame>?, status: SteamStatus = SteamStatus.Ready): GamesViewModel {
        if (owned == null) host = FakeHost(listed = null)
        val starter = GameIntentStarter { _: LaunchIntent -> false }
        val launcher = GameLauncher(host, starter, recorder = { _, _, _ -> }, findGame = { _, _ -> null }, clock = { Instant.EPOCH })
        val steam = FakeSteam(owned, status)
        return GamesViewModel(ProfileId("owner"), GameLibrary(steam, host), steam, host, launcher)
    }

    private fun show(viewModel: GamesViewModel) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        rule.setContent { Host(viewModel, ImageLoader.Builder(context).build()) }
        rule.waitForIdle()
    }

    @Composable
    private fun Host(viewModel: GamesViewModel, imageLoader: ImageLoader) {
        val holder = rememberSaveableStateHolder()
        val current = openPage
        if (current == null) {
            holder.SaveableStateProvider("games") {
                Box(Modifier.focusRequester(contentFocus).focusGroup()) {
                    GamesScreen(
                        viewModel = viewModel,
                        imageLoader = imageLoader,
                        overlayOpen = false,
                        onOpenMenu = { menuOpened++ },
                        onOpenPage = { opened += it; openPage = it },
                        onSetUpSteam = { setUpTapped++ },
                    )
                }
            }
        } else {
            Box(Modifier.testTag(PAGE_TAG).focusable()) { Text("Game page") }
        }
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    @Test
    fun downFromPillsEntersGrid() {
        show(viewModel(games))
        rule.onNodeWithText("STREAMS FROM PC").requestFocus()
        press(Key.DirectionDown)
        rule.onNodeWithTag(gameTag("steam:1")).assertIsFocused()
    }

    @Test
    fun upFromFirstRowReturnsToPills() {
        show(viewModel(games))
        rule.onNodeWithTag(gameTag("steam:2")).requestFocus()
        press(Key.DirectionUp)
        rule.onNodeWithText("ALL GAMES").assertIsFocused()
    }

    @Test
    fun leftOnFirstColumnOpensMenu() {
        show(viewModel(games))
        rule.onNodeWithTag(gameTag("steam:1")).requestFocus()
        press(Key.DirectionLeft)
        assertEquals(1, menuOpened)
        rule.onNodeWithTag(gameTag("steam:2")).requestFocus()
        press(Key.DirectionLeft)
        assertEquals(1, menuOpened)
        rule.onNodeWithTag(gameTag("steam:1")).assertIsFocused()
    }

    @Test
    fun okOpensGamePage() {
        show(viewModel(games))
        rule.onNodeWithTag(gameTag("steam:3")).requestFocus()
        press(Key.DirectionCenter)
        assertEquals(listOf<Page>(Page.Game("steam:3")), opened)
    }

    @Test
    fun backFromGamePageReturnsFocusToTheSameCapsule() {
        show(viewModel(games))
        rule.onNodeWithTag(gameTag("steam:3")).requestFocus()
        press(Key.DirectionCenter)
        rule.onNodeWithTag(PAGE_TAG).assertExists()
        rule.runOnIdle { openPage = null }
        rule.waitForIdle()
        rule.onNodeWithTag(gameTag("steam:3")).assertIsFocused()
    }

    @Test
    fun signedOutOffersSteamSetUp() {
        show(viewModel(null, SteamStatus.NotSetUp))
        rule.onNodeWithText("Connect Steam to see your games here.").assertExists()
        rule.onNodeWithText(SET_UP_STEAM_LABEL).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, setUpTapped)
    }

    @Test
    fun upFromFirstCardGoesToTheWakePill() {
        asleepHost()
        show(viewModel(games))
        rule.onNodeWithTag(gameTag("steam:1")).requestFocus()
        press(Key.DirectionUp)
        rule.onNodeWithTag(WAKE_PC_TAG).assertIsFocused()
    }

    @Test
    fun upFromSecondCardSkipsTheWakePillForTheSelectedFilter() {
        asleepHost()
        show(viewModel(games))
        rule.onNodeWithTag(gameTag("steam:2")).requestFocus()
        press(Key.DirectionUp)
        rule.onNodeWithText("ALL GAMES").assertIsFocused()
    }

    @Test
    fun downFromWakePillEntersGrid() {
        asleepHost()
        show(viewModel(games))
        rule.onNodeWithTag(WAKE_PC_TAG).requestFocus()
        press(Key.DirectionDown)
        rule.onNodeWithTag(gameTag("steam:1")).assertIsFocused()
    }

    @Test
    fun upFromWakePillReturnsToThePills() {
        asleepHost()
        show(viewModel(games))
        rule.onNodeWithTag(WAKE_PC_TAG).requestFocus()
        press(Key.DirectionUp)
        rule.onNodeWithText("ALL GAMES").assertIsFocused()
    }

    @Test
    fun leftOnWakePillOpensMenu() {
        asleepHost()
        show(viewModel(games))
        rule.onNodeWithTag(WAKE_PC_TAG).requestFocus()
        press(Key.DirectionLeft)
        assertEquals(1, menuOpened)
    }

    @Test
    fun wakingTheHostKeepsFocusOnTheGridWhenThePillGoesAway() {
        asleepHost()
        show(viewModel(games))
        rule.onNodeWithTag(WAKE_PC_TAG).requestFocus()
        press(Key.DirectionCenter)
        assertEquals(1, host.wakeCalls)
        rule.onNodeWithTag(WAKE_PC_TAG).assertDoesNotExist()
        rule.onNodeWithTag(gameTag("steam:1")).assertIsFocused()
    }

    private companion object {
        const val PAGE_TAG = "game-page-stub"
    }
}
