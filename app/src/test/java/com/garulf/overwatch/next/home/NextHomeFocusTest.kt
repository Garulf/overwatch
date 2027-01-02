package com.garulf.overwatch.next.home

import android.app.Application
import android.os.Looper
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.steamEntry
import com.garulf.overwatch.games.ui.LocalTileOptions
import com.garulf.overwatch.games.ui.TileAction
import com.garulf.overwatch.games.ui.TileOptions
import com.garulf.overwatch.home.HomeViewModel
import com.garulf.overwatch.home.NetworkKind
import com.garulf.overwatch.home.band.BandRowKind
import com.garulf.overwatch.home.band.HomeRows
import com.garulf.overwatch.home.themes.MOVIE_THEMES
import com.garulf.overwatch.home.themes.RowSubject
import com.garulf.overwatch.home.themes.ThemedRow
import com.garulf.overwatch.home.themes.ThemedRows
import com.garulf.overwatch.home.themes.shuffleKey
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.ui.nextCardTag
import com.garulf.overwatch.next.ui.nextRowTag
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.plex.live.FakeLiveSource
import com.garulf.overwatch.plex.live.LiveFavorites
import com.garulf.overwatch.plex.live.LiveGuide
import com.garulf.overwatch.plex.live.LiveHistory
import com.garulf.overwatch.plex.live.LiveHomeViewModel
import com.garulf.overwatch.plex.live.Programme
import com.garulf.overwatch.plex.live.liveChannel
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.ui.LocalDisplay
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.weather.WeatherState
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private val NOW = Instant.parse("2026-12-10T15:00:00Z").toEpochMilli()
private const val DAY = 24 * 60 * 60_000L
private const val HOUR = 60 * 60_000L
private const val LOAD_MS = 200L

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextHomeFocusTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val apps = listOf("alpha", "bravo").map {
        LaunchableApp("pkg.$it", "$it.Main", it.replaceFirstChar(Char::uppercase), isLeanback = true)
    }
    private val stats = apps.mapIndexed { index, app -> LaunchStat("owner", app.itemKey, NOW - (index + 1) * 3_600_000L, 1) }
    private val arrival = plexItem("new").copy(title = "Arrival", art = "/art/new", addedAt = NOW - DAY)
    private val recent = MutableStateFlow(listOf(arrival))
    private val tileOptions = TileOptions()
    private val games = MutableStateFlow(emptyList<GameEntry>())
    private val openedPages = mutableListOf<Page>()
    private val launched = mutableListOf<String>()
    private val resumed = mutableListOf<String>()
    private val shellEvents = mutableListOf<ShellEvent>()
    private val homePresses = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var overlayOpen by mutableStateOf(false)

    @Before
    fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    @Test
    fun homeOpensOnTheHeroAndPlaysIt() {
        render()
        primary().assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("new"), resumed)
        press(Key.DirectionRight)
        compose.onNodeWithText("Details").assertExists()
        press(Key.DirectionCenter)
        assertEquals(listOf<Page>(Page.Details("new")), openedPages)
    }

    @Test
    fun defaultSlideshowShowsTheTimerAboveContinueWatching() {
        render(watching = listOf(started))
        compose.onNodeWithTag(HERO_DOTS_TAG).assertIsDisplayed()
        compose.onNodeWithTag(FEATURED_TAG).assertDoesNotExist()
        assertEquals(380.dp, rowTop(CONTINUE_ROW))
    }

    @Test
    fun featuredRowFollowsTheTimerUntilTheViewerChoosesASlide() {
        compose.mainClock.autoAdvance = false
        render(featured = true, watching = listOf(started))
        val row = compose.onNodeWithTag(FEATURED_TAG)
        compose.onNodeWithTag(HERO_DOTS_TAG).assertDoesNotExist()
        primary().assertIsDisplayed()
        compose.onNodeWithText("Details").assertIsDisplayed()
        assertEquals(380.dp, compose.onNodeWithText("Featured").getBoundsInRoot().top)
        compose.onNodeWithTag(nextRowTag(CONTINUE_ROW)).assertIsNotDisplayed()
        row.assertIsFocused().assertContentDescriptionEquals("Dune, 1 of 2")
        compose.mainClock.advanceTimeBy(9_500)
        row.assertIsFocused().assertContentDescriptionEquals("Arrival, 2 of 2")
        press(Key.DirectionLeft)
        compose.mainClock.advanceTimeBy(10_000)
        row.assertIsFocused().assertContentDescriptionEquals("Dune, 1 of 2")
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf<Page>(Page.Details("new")), openedPages)
        assertTrue(resumed.isEmpty())
    }

    @Test
    fun featuredRowHandsFocusToTheButtonsAndRowsAndResumesAfterReturning() {
        compose.mainClock.autoAdvance = false
        render(featured = true, watching = listOf(started))
        val row = compose.onNodeWithTag(FEATURED_TAG)
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        card(CONTINUE_ROW, "plex:started").assertIsFocused()
        press(Key.DirectionUp)
        row.assertIsFocused().assertContentDescriptionEquals("Arrival, 2 of 2")
        compose.mainClock.advanceTimeBy(9_500)
        row.assertContentDescriptionEquals("Dune, 1 of 2")
        press(Key.DirectionUp)
        primary().assertIsFocused()
        press(Key.DirectionUp)
        section(MenuItem.GAMES).assertIsFocused()
        press(Key.DirectionDown)
        primary().assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithText("Details").assertIsFocused()
        press(Key.DirectionDown)
        row.assertIsFocused()
    }

    @Test
    fun playUsesTheSlideChosenInFeatured() {
        render(featured = true, watching = listOf(started))
        press(Key.DirectionRight)
        press(Key.DirectionUp)
        primary().assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("new"), resumed)
    }

    @Test
    fun featuredRowHandlesOneSlideAndFallsBackToHomeWhenItDisappears() {
        render(featured = true)
        press(Key.DirectionRight)
        compose.onNodeWithTag(FEATURED_TAG).assertIsFocused().assertContentDescriptionEquals("Arrival, 1 of 1")
        recent.value = emptyList()
        settle()
        compose.onNodeWithTag(FEATURED_TAG).assertDoesNotExist()
        card(RECENT_ROW, "app:pkg.alpha").assertIsFocused()
    }

    @Test
    fun featuredGameOpensItsPageWithoutStartingPlay() {
        val game = steamEntry(620, "Portal 2", lastPlayedAt = NOW)
        games.value = listOf(game)
        recent.value = emptyList()
        render(featured = true)
        compose.onNodeWithTag(FEATURED_TAG).assertIsFocused()
        primary().assertIsDisplayed().assertTextEquals("Play")
        press(Key.DirectionCenter)
        assertEquals(listOf<Page>(Page.Game(game.key)), openedPages)
        assertTrue(tileOptions.action == null)
    }

    @Test
    fun gameHeroPlaysDirectlyAndOpensTheGamePageOnDetails() {
        val game = steamEntry(620, "Portal 2", lastPlayedAt = NOW)
        games.value = listOf(game)
        recent.value = emptyList()
        render()
        primary().assertIsFocused().assertTextEquals("Play")
        press(Key.DirectionCenter)
        assertEquals(TileAction.PLAY, tileOptions.action)
        assertEquals(game.key, tileOptions.item?.key)
        assertTrue(openedPages.isEmpty())

        compose.runOnIdle { tileOptions.close() }
        press(Key.DirectionRight)
        compose.onNodeWithText("Details").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf<Page>(Page.Game(game.key)), openedPages)
    }

    @Test
    fun downHandsOverToTheRowsAndUpComesBack() {
        render()
        assertEquals(380.dp, rowTop(RECENT_ROW))
        press(Key.DirectionDown)
        card(RECENT_ROW, "app:pkg.alpha").assertIsFocused()
        assertEquals(88.dp, rowTop(RECENT_ROW))
        press(Key.DirectionUp)
        primary().assertIsFocused()
        press(Key.DirectionUp)
        section(MenuItem.GAMES).assertIsFocused()
        press(Key.DirectionDown)
        primary().assertIsFocused()
    }

    @Test
    fun menuGoesToTheBarFromTheRows() {
        render()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.Menu)
        section(MenuItem.GAMES).assertIsFocused()
        assertEquals(emptyList<ShellEvent>(), shellEvents)
    }

    @Test
    fun eachRowGoesBackToTheCardItLeft() {
        render()
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        card(RECENT_ROW, "app:pkg.bravo").assertIsFocused()
        press(Key.DirectionDown)
        card(BandRowKind.WHATS_NEW.name, "plex:new").assertIsFocused()
        assertEquals(88.dp, rowTop(BandRowKind.WHATS_NEW.name))
        press(Key.DirectionUp)
        card(RECENT_ROW, "app:pkg.bravo").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("pkg.bravo"), launched)
    }

    @Test
    fun aRowThatEmptiesPassesFocusToItsNeighbour() {
        render()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        card(BandRowKind.WHATS_NEW.name, "plex:new").assertIsFocused()
        recent.value = emptyList()
        settle()
        card(BandRowKind.APPS.name, "pkg.alpha").assertIsFocused()
    }

    @Test
    fun withoutSlidesTheRowsHoldTheScreen() {
        recent.value = emptyList()
        render()
        card(RECENT_ROW, "app:pkg.alpha").assertIsFocused()
        assertEquals(88.dp, rowTop(RECENT_ROW))
        press(Key.DirectionUp)
        section(MenuItem.GAMES).assertIsFocused()
    }

    @Test
    fun theHomeButtonGoesToTheHeroAndThenTheBar() {
        render()
        press(Key.DirectionDown)
        pressHome()
        primary().assertIsFocused()
        pressHome()
        section(MenuItem.GAMES).assertIsFocused()
    }

    @Test
    fun backReturnsToTheHero() {
        render()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        compose.activity.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        primary().assertIsFocused()
    }

    @Test
    fun moreOpensAMenuAndBackClosesIt() {
        render()
        press(Key.DirectionUp)
        press(Key.DirectionRight, times = 4)
        compose.onNodeWithTag(MORE_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Household").assertExists()
        compose.activity.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        compose.onNodeWithTag(MORE_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionCenter)
        assertEquals(listOf<ShellEvent>(ShellEvent.Choose(MenuItem.APPS)), shellEvents)
    }

    @Test
    fun focusReturnsToTheIconThatOpenedAPanel() {
        render()
        press(Key.DirectionUp)
        press(Key.DirectionRight, times = 6)
        press(Key.DirectionCenter)
        assertTrue(shellEvents.single() is ShellEvent.OpenQuickAccess)
        val opener = compose.onNodeWithTag(NEXT_BAR_TAG)
        opener.assertExists()
        overlayOpen = true
        settle()
        overlayOpen = false
        settle()
        press(Key.DirectionCenter)
        assertEquals(2, shellEvents.size)
        assertEquals(shellEvents[0], shellEvents[1])
    }

    @Test
    fun aThemedRowWaitsForTheSelectionToLeaveTheRowsBeforeItChanges() {
        render(themedRows())
        val (first, second) = themeSubjects.map { it.id }
        press(Key.DirectionDown, times = 3)
        card(first.name, shuffleKey(first)).assertIsFocused()

        themedClock += HOUR
        bandTick.tryEmit(Unit)
        settle()
        card(first.name, shuffleKey(first)).assertIsFocused()

        press(Key.DirectionUp, times = 2)
        card(RECENT_ROW, "app:pkg.alpha").assertIsFocused()
        compose.onNodeWithTag(nextRowTag(first.name)).assertDoesNotExist()
        press(Key.DirectionDown, times = 2)
        card(second.name, shuffleKey(second)).assertIsFocused()
    }

    @Test
    fun shuffleStartsFromItsCardAndStopsWhenTheRowsAreLeft() {
        val titles = CompletableDeferred<List<PlexItem>>()
        render(themedRows { titles.await() })
        press(Key.DirectionDown, times = 3)
        press(Key.DirectionCenter)
        press(Key.DirectionUp, times = 2)
        titles.complete(listOf(plexItem("1")))
        settle()
        assertEquals(emptyList<List<String>>(), shuffled)

        press(Key.DirectionDown, times = 2)
        press(Key.DirectionCenter)
        assertEquals(listOf(listOf("1")), shuffled)
    }

    private val channels = (1..8).map { liveChannel("$it") }
    private val liveAllowed = MutableStateFlow(true)
    private val liveStore by lazy {
        ApplicationProvider.getApplicationContext<android.content.Context>().getSharedPreferences("home_live", android.content.Context.MODE_PRIVATE)
    }
    private val liveFavorites by lazy { LiveFavorites(liveStore, com.garulf.overwatch.profile.ProfileId("favorites")) }
    private val liveHistory by lazy { LiveHistory(liveStore, com.garulf.overwatch.profile.ProfileId("history")) }
    private val watchedLive = mutableListOf<String>()

    private val homeRows = MutableStateFlow(HomeRows())
    private lateinit var homeModel: HomeViewModel

    private fun homeLive(load: Boolean = true): HomeLive {
        val at = System.currentTimeMillis()
        val source = FakeLiveSource(
            lineup = channels,
            schedule = channels.associate {
                it.id to listOf(Programme("Show ${it.key}", null, null, at - HOUR, at + HOUR, "https://example.test/${it.key}.jpg"))
            },
        )
        val model = LiveHomeViewModel(LiveGuide(listOf(source)), liveFavorites, liveHistory, liveAllowed)
        if (load) runBlocking { withTimeoutOrNull(LOAD_MS) { model.keepFresh() } }
        return HomeLive(
            model,
            watch = { channel, among -> watchedLive += "${channel.key} of ${among.size}" },
        )
    }

    private val liveRow = BandRowKind.LIVE.name

    private fun liveCard(key: String) = card(liveRow, "live:FREE:$key")

    @Test
    fun aLiveCardPlaysItsChannelAndTheLastCardOpensLiveTv() {
        render(live = homeLive())
        press(Key.DirectionDown, times = 2)
        liveCard("1").assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf("2 of 8"), watchedLive)
        press(Key.DirectionRight, times = 7)
        card(liveRow, "live-tv").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf<ShellEvent>(ShellEvent.Choose(MenuItem.LIVE_TV)), shellEvents)
    }

    @Test
    fun theLiveHeroWatchesAndOpensTheGuide() {
        render(live = homeLive())
        primary().assertIsFocused().assertTextEquals("Watch")
        press(Key.DirectionCenter)
        assertEquals(listOf("1 of 8"), watchedLive)
        press(Key.DirectionRight)
        compose.onNodeWithText("Guide").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf<ShellEvent>(ShellEvent.Choose(MenuItem.LIVE_TV)), shellEvents)
    }

    @Test
    fun okOnALivePictureInFeaturedPlaysIt() {
        render(featured = true, live = homeLive())
        compose.onNodeWithTag(FEATURED_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("1 of 8"), watchedLive)
    }

    @Test
    fun comingBackFromTheLivePlayerKeepsTheCard() {
        render(live = homeLive())
        press(Key.DirectionDown, times = 2)
        press(Key.DirectionRight)
        liveCard("2").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("2 of 8"), watchedLive)
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        shadowOf(Looper.getMainLooper()).idleFor(10, TimeUnit.SECONDS)
        assertFalse(homeModel.band.value.loaded)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        settle()
        assertTrue(homeModel.band.value.loaded)
        liveCard("2").assertIsFocused()
    }

    @Test
    fun aHiddenLiveRowIsNotLoaded() {
        val live = homeLive(load = false)
        homeRows.value = HomeRows().show(BandRowKind.LIVE, false)
        render(live = live)
        assertNull(live.model.state.value.channels)
        homeRows.value = HomeRows()
        settle()
        assertEquals(8, live.model.state.value.channels?.size)
    }

    @Test
    fun aLiveRowThatLoadsLateLeavesTheHeroAlone() {
        liveAllowed.value = false
        render(live = homeLive())
        primary().assertIsFocused().assertTextEquals("Play")
        liveAllowed.value = true
        settle()
        compose.onNodeWithTag(nextRowTag(liveRow)).assertExists()
        primary().assertIsFocused().assertTextEquals("Play")
        press(Key.DirectionCenter)
        assertEquals(listOf("new"), resumed)
    }

    @Test
    fun focusFollowsALiveCardThatMovesToTheFront() {
        channels.forEach { liveHistory.watched(it.id) }
        render(live = homeLive())
        press(Key.DirectionDown, times = 2)
        liveCard("8").assertIsFocused()
        press(Key.DirectionRight, times = 7)
        liveCard("1").assertIsFocused()
        liveHistory.watched(channels.first().id)
        settle()
        liveCard("1").assertIsFocused()
        press(Key.DirectionRight)
        liveCard("8").assertIsFocused()
    }

    @Test
    fun aLiveFavoriteThatIsRemovedPassesFocusToItsNeighbour() {
        liveFavorites.toggle(channels[0].id)
        liveFavorites.toggle(channels[1].id)
        render(live = homeLive())
        press(Key.DirectionDown, times = 2)
        liveCard("1").assertIsFocused()
        liveFavorites.toggle(channels[0].id)
        settle()
        liveCard("2").assertIsFocused()
    }

    @Test
    fun theLiveRowGoesWithItsPermission() {
        render(live = homeLive())
        press(Key.DirectionDown, times = 2)
        liveCard("1").assertIsFocused()
        liveAllowed.value = false
        settle()
        compose.onNodeWithTag(nextRowTag(liveRow)).assertDoesNotExist()
        card(BandRowKind.WHATS_NEW.name, "plex:new").assertIsFocused()
    }

    private val themeSubjects = MOVIE_THEMES.take(2).map { RowSubject.Theme(it) }
    private val shuffled = mutableListOf<List<String>>()
    private val bandTick = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }
    private var themedClock = NOW

    private fun themedRows(all: suspend () -> List<PlexItem> = { emptyList() }) = ThemedRows(
        viewer = flowOf(PlexViewer(OWNER_PROFILE, "server", null, true)),
        builtInPlayer = flowOf(true),
        choose = { _, request ->
            val subject = themeSubjects[if (request.previous.isEmpty()) 0 else 1]
            listOf(ThemedRow(subject, listOf(plexItem("${subject.id.key}-1"))))
        },
        all = { _, _, _ -> all() },
        play = { _, movies -> shuffled.add(movies.map { it.ratingKey }) },
        library = { emptyList() },
        mayBeStreaming = { false },
        now = { themedClock },
        zone = { ZoneOffset.UTC },
    )

    private fun primary(): SemanticsNodeInteraction = compose.onNodeWithTag(HERO_PRIMARY_TAG)

    private fun section(item: MenuItem): SemanticsNodeInteraction = compose.onNodeWithTag(nextSectionTag(item))

    private fun card(row: String, key: String): SemanticsNodeInteraction = compose.onNodeWithTag(nextCardTag(row, key))

    private fun rowTop(row: String) = compose.onNodeWithTag(nextRowTag(row)).getBoundsInRoot().top

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        compose.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    private fun pressHome() {
        assertTrue(homePresses.tryEmit(Unit))
        settle()
    }

    private fun settle() = repeat(6) {
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
    }

    private val started = plexItem("started").copy(
        title = "Dune", art = "/art/started", lastViewedAt = NOW - HOUR, viewOffsetMs = 60_000L,
    )

    private fun render(
        themed: ThemedRows? = null,
        featured: Boolean = false,
        watching: List<PlexItem> = emptyList(),
        live: HomeLive? = null,
    ) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val imageLoader = ImageLoader.Builder(context).build()
        val sceneLoader = NextSceneLoader(context, imageLoader, worker = Dispatchers.Unconfined)
        val viewModel = viewModel(recent, themed, watching, liveRow = live != null).also { homeModel = it }
        compose.setContent {
            OverwatchTheme {
                CompositionLocalProvider(
                    LocalDisplay provides DisplaySettings(featuredRow = featured),
                    LocalTileOptions provides tileOptions,
                ) {
                    NextHomeScreen(
                        viewModel = viewModel,
                        network = MutableStateFlow(NetworkKind.WIFI),
                        imageLoader = imageLoader,
                        sceneLoader = sceneLoader,
                        overlayOpen = overlayOpen,
                        onShellEvent = { shellEvents += it },
                        profile = null,
                        onOpenProfiles = {},
                        recentRequests = homePresses,
                        live = live,
                    )
                }
            }
        }
        settle()
    }

    private fun viewModel(
        recent: MutableStateFlow<List<PlexItem>>,
        themed: ThemedRows?,
        watching: List<PlexItem>,
        liveRow: Boolean,
    ) = HomeViewModel(
        liveRow = flowOf(liveRow),
        homeRows = homeRows,
        continueWatching = flowOf(watching),
        apps = MutableStateFlow(apps),
        launchStats = flowOf(stats),
        appPrefs = flowOf(emptyList()),
        weather = MutableStateFlow(WeatherState(null, null, TemperatureUnit.CELSIUS, loaded = false)),
        lowEffects = flowOf(false),
        launchApp = { launched += it.packageName; LaunchResult.Started },
        refreshWeather = {},
        zone = { ZoneOffset.UTC },
        openPage = { openedPages += it },
        now = { NOW },
        games = games,
        videos = flowOf(emptyList()),
        computeDispatcher = Dispatchers.Unconfined,
        recent = recent,
        bandTick = bandTick,
        themed = themed,
        resumePlex = { resumed += it.ratingKey; true },
    )
}
