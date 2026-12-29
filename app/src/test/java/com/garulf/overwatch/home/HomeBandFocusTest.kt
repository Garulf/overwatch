package com.garulf.overwatch.home

import androidx.compose.ui.test.onNodeWithText
import com.garulf.overwatch.ui.footer.WithFooter
import android.app.Application
import android.view.View
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.steamEntry
import com.garulf.overwatch.home.band.BAND_ROW_HEIGHT
import com.garulf.overwatch.home.band.BandCard
import com.garulf.overwatch.home.band.BandRowKind
import com.garulf.overwatch.home.band.HomeRows
import com.garulf.overwatch.home.band.LOWER_BAND_TAG
import com.garulf.overwatch.home.band.bandCardTag
import com.garulf.overwatch.home.band.bandRowTag
import com.garulf.overwatch.home.themes.MOVIE_THEMES
import com.garulf.overwatch.home.themes.RowSubject
import com.garulf.overwatch.home.themes.ThemedRow
import com.garulf.overwatch.home.themes.ThemedRows
import com.garulf.overwatch.home.themes.shuffleKey
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.ui.LauncherDisplay
import com.garulf.overwatch.ui.footer.FOOTER_TAG
import com.garulf.overwatch.ui.LocalRecomposeProbe
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.watchlater.SavedTitle
import com.garulf.overwatch.watchlater.watchLaterCards
import com.garulf.overwatch.weather.WeatherState
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.play.VideoLaunch
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private val NOW = Instant.parse("2026-12-10T15:00:00Z").toEpochMilli()
private const val DAY = 24 * 60 * 60_000L
private val UNSLID_BAND_TOP = 73.5.dp + 193.5.dp + 73.5.dp
private val SLID_ROW_TOP = TOP_BAR_HEIGHT + 30.dp

private fun recentMovie(key: String, addedAt: Long = NOW - DAY) = plexItem(key).copy(addedAt = addedAt)

private fun recentEpisode(key: String, showKey: String) = plexItem(key, kind = PlexKind.EPISODE).copy(
    addedAt = NOW - 2 * DAY,
    grandparentRatingKey = showKey,
    grandparentTitle = "Show $showKey",
    parentIndex = 1,
    index = 2,
)

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class HomeBandFocusTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val apps = listOf("alpha", "bravo", "charlie", "delta").map {
        LaunchableApp("pkg.$it", "$it.Main", it.replaceFirstChar(Char::uppercase), isLeanback = true)
    }
    private val stats = apps.mapIndexed { index, app -> LaunchStat("owner", "app:${app.packageName}", NOW - (index + 1) * 3_600_000L, 1) }
    private val video = YouTubeVideo("v0000000001", ChannelId("UC01"), "Channel One", "Video one", NOW - 3_600_000L)
    private val videoKey = "youtube:${video.videoId}"
    private val oldMovie = plexItem("old").copy(addedAt = NOW - 30 * DAY)
    private val backToIt = steamEntry(70, "Game Seventy", lastPlayedAt = NOW - 30 * DAY, foreverMin = 900)
    private val openedPages = mutableListOf<Page>()
    private val launchedPackages = mutableListOf<String>()
    private val shellEvents = mutableListOf<ShellEvent>()
    private val statsFlow = MutableStateFlow(stats)
    private val rows = MutableStateFlow(HomeRows())
    private val played = mutableListOf<String>()
    private var overlayOpen by mutableStateOf(false)
    private val homePresses = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    @Before
    fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    @Test
    fun recentHeadingHidesAfterEightSecondsAndReturnsOnShelfNavigation() {
        render()
        compose.onNodeWithText("Recent").assertExists()
        compose.mainClock.advanceTimeBy(8_600)
        compose.onNodeWithText("Recent").assertDoesNotExist()
        press(Key.DirectionRight)
        compose.onNodeWithText("Recent").assertExists()
    }

    @Test
    fun downFromShelfEntersTheFirstRowAndRowsStack() {
        render()
        press(Key.DirectionDown)
        card(videoKey).assertIsFocused()
        press(Key.DirectionDown)
        card("plex:old").assertIsFocused()
        press(Key.DirectionUp)
        card(videoKey).assertIsFocused()
        press(Key.DirectionUp)
        capsule(0).assertIsFocused()
    }

    @Test
    fun homeOnTheMainPageSelectsTheMostRecentTile() {
        render()
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        capsule(2).assertIsFocused()
        pressHome()
        capsule(0).assertIsFocused()

        press(Key.DirectionDown)
        press(Key.DirectionRight)
        card("plex:m1").assertIsFocused()
        pressHome()
        capsule(0).assertIsFocused()
        assertEquals(UNSLID_BAND_TOP, bandTop())

        press(Key.DirectionUp)
        compose.onNode(hasContentDescription("Search") and isFocused()).assertExists()
        pressHome()
        capsule(0).assertIsFocused()
    }

    @Test
    fun homeBehindAnOverlayLeavesTheShelfAlone() {
        render()
        press(Key.DirectionRight)
        overlayOpen = true
        settle()
        pressHome()
        overlayOpen = false
        settle()
        capsule(1).assertIsFocused()
    }

    @Test
    fun downBeforeBandLoadsKeepsShelfFocus() {
        val viewModel = viewModel(recent = kotlinx.coroutines.flow.flow { kotlinx.coroutines.awaitCancellation() })
        setHome { Home(viewModel) }
        compose.onNodeWithTag(bandRowTag(BandRowKind.WHATS_NEW)).assertDoesNotExist()
        press(Key.DirectionDown)
        capsule(0).assertIsFocused()
    }

    @Test
    fun topBarWaitsForTheShelfOnFirstOpen() {
        val appsFlow = MutableStateFlow<List<LaunchableApp>?>(null)
        val viewModel = viewModel(appsFlow = appsFlow)
        compose.setContent { OverwatchTheme { Home(viewModel) } }
        settle()
        compose.onNode(hasContentDescription("Search")).requestFocus()
        settle()
        compose.onNode(hasContentDescription("Search") and isFocused()).assertDoesNotExist()
        appsFlow.value = apps
        settle()
        capsule(0).assertIsFocused()
    }

    @Test
    fun upFromTheFirstRowFocusesSelectedCapsule() {
        render()
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        capsule(2).assertIsFocused()
        press(Key.DirectionDown)
        press(Key.DirectionUp)
        capsule(2).assertIsFocused()
    }

    @Test
    fun bandFocusSlidesTheFocusedRowUnderTheTopBar() {
        render()
        assertEquals(UNSLID_BAND_TOP, bandTop())
        press(Key.DirectionDown)
        assertEquals(SLID_ROW_TOP, rowTop(BandRowKind.WHATS_NEW))
        press(Key.DirectionRight)
        assertEquals(SLID_ROW_TOP, rowTop(BandRowKind.WHATS_NEW))
        press(Key.DirectionDown)
        assertEquals(SLID_ROW_TOP, rowTop(BandRowKind.RECOMMENDED))
        repeat(2) { press(Key.DirectionUp) }
        capsule(0).assertIsFocused()
        assertEquals(UNSLID_BAND_TOP, bandTop())
    }

    @Test
    fun topBarDoesNotSlide() {
        render()
        val before = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().last().boundsInRoot.top
        press(Key.DirectionDown)
        val after = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().last().boundsInRoot.top
        assertEquals(before, after)
    }

    @Test
    fun leftOpensTheMenuOnlyFromTheFirstCardInALowerRow() {
        render()
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionLeft)
        card(videoKey).assertIsFocused()
        assertTrue(shellEvents.isEmpty())
        press(Key.DirectionLeft)
        assertEquals(listOf(ShellEvent.OpenMenu), shellEvents)
    }

    @Test
    fun backFromTheTopBarReturnsToTheSelectedRecentTile() {
        render()
        press(Key.DirectionRight)
        press(Key.DirectionUp)
        compose.onNode(hasContentDescription("Search") and isFocused()).assertExists()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        capsule(1).assertIsFocused()
    }

    @Test
    fun backFromBandReturnsToShelf() {
        render()
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        card("plex:old").assertIsFocused()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        capsule(1).assertIsFocused()
        assertEquals(UNSLID_BAND_TOP, bandTop())
    }

    @Test
    fun okOnCardCallsOpen() {
        render()
        listOf("plex:m1", "plex:e1", videoKey, "plex:old", "game:${backToIt.key}").forEach(::clickCard)

        assertEquals(listOf(Page.Details("m1"), Page.Details("e1"), Page.Details("old"), Page.Game(backToIt.key)), openedPages)
        assertEquals(listOf(video.videoId), played)
    }

    @Test
    fun focusReturnsToCardAfterPage() {
        var page by mutableStateOf(false)
        val content = FocusRequester()
        val viewModel = viewModel()
        setHome {
            val holder = rememberSaveableStateHolder()
            Box(Modifier.fillMaxSize().focusRequester(content).focusGroup()) {
                if (page) {
                    holder.SaveableStateProvider("page") { Box(Modifier.fillMaxSize().focusable()) }
                } else {
                    holder.SaveableStateProvider("home") { Home(viewModel) }
                }
            }
            LaunchedEffect(page) { content.requestFocus() }
        }
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        card("plex:m1").assertIsFocused()

        page = true
        settle()
        page = false
        settle()
        card("plex:m1").assertIsFocused()
        assertEquals(SLID_ROW_TOP, rowTop(BandRowKind.WHATS_NEW))

        press(Key.DirectionDown)
        press(Key.DirectionRight)
        card("game:${backToIt.key}").assertIsFocused()
        page = true
        settle()
        page = false
        settle()
        card("game:${backToIt.key}").assertIsFocused()
        assertEquals(SLID_ROW_TOP, rowTop(BandRowKind.RECOMMENDED))
    }

    @Test
    fun overlayOverBandKeepsBackAndFocusIntact() {
        var shellBacks = 0
        val content = FocusRequester()
        val overlay = FocusRequester()
        val viewModel = viewModel()
        setHome {
            Box(Modifier.fillMaxSize()) {
                BackHandler { shellBacks++ }
                Box(Modifier.fillMaxSize().focusRequester(content).focusGroup()) { Home(viewModel) }
                Box(Modifier.size(10.dp).focusRequester(overlay).focusable())
            }
            LaunchedEffect(overlayOpen) { if (overlayOpen) overlay.requestFocus() else content.requestFocus() }
        }
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        card("plex:m1").assertIsFocused()

        overlayOpen = true
        settle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        assertEquals(1, shellBacks)
        assertEquals(SLID_ROW_TOP, rowTop(BandRowKind.WHATS_NEW))

        overlayOpen = false
        settle()
        compose.onNodeWithTag(bandCardTag("plex:m1")).assertIsFocused()
        assertEquals(SLID_ROW_TOP, rowTop(BandRowKind.WHATS_NEW))
    }

    @Test
    fun cardAndRowDroppingOutBehindOverlayDoNotMoveFocus() {
        val recent = MutableStateFlow(listOf(recentMovie("m1")))
        val overlay = FocusRequester()
        val viewModel = viewModel(recent = recent)
        setHome {
            Box(Modifier.fillMaxSize()) {
                Home(viewModel)
                if (overlayOpen) Box(Modifier.size(10.dp).testTag("overlay").focusRequester(overlay).focusable())
            }
            LaunchedEffect(overlayOpen) { if (overlayOpen) overlay.requestFocus() }
        }
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        card("plex:m1").assertIsFocused()

        overlayOpen = true
        settle()
        recent.value = emptyList()
        settle()

        compose.onNodeWithTag(bandCardTag("plex:m1")).assertDoesNotExist()
        compose.onNode(hasAnyAncestor(hasTestTag(LOWER_BAND_TAG)) and isFocused()).assertDoesNotExist()
        assertEquals(SLID_ROW_TOP, rowTop(BandRowKind.WHATS_NEW))

        rows.value = rows.value.show(BandRowKind.WHATS_NEW, false)
        settle()
        compose.onNodeWithTag(bandRowTag(BandRowKind.WHATS_NEW)).assertDoesNotExist()
        compose.onNodeWithTag("overlay").assertIsFocused()
    }

    @Test
    fun profileSwitchResetsBand() {
        val models = mapOf(
            "a" to viewModel(),
            "b" to viewModel(recent = flowOf(listOf(recentMovie("b1")))),
        )
        var active by mutableStateOf("a")
        setHome { key(active) { Home(models.getValue(active)) } }
        repeat(2) { press(Key.DirectionDown) }
        card("plex:old").assertIsFocused()

        active = "b"
        settle()
        capsule(0).assertIsFocused()
        assertEquals(UNSLID_BAND_TOP, bandTop())
        compose.onNode(hasAnyAncestor(hasTestTag(LOWER_BAND_TAG)) and isFocused()).assertDoesNotExist()
        compose.onNodeWithTag(bandCardTag("plex:m1")).assertDoesNotExist()
        compose.onNodeWithTag(bandCardTag("plex:b1")).assertExists()
    }

    @Test
    fun returningUserStartsOnTheFirstRecentTileInsteadOfTheAvatar() {
        val viewModel = viewModel()
        val avatar = hasContentDescription("Profile: ${OWNER_SEED.name}")
        var arrival by mutableStateOf(1L)
        setHome { key(arrival) { Home(viewModel, OWNER_SEED) } }
        press(Key.DirectionRight)
        compose.onNode(avatar).requestFocus()
        settle()
        press(Key.DirectionCenter)
        assertTrue(overlayOpen)

        overlayOpen = false
        settle()
        compose.onNode(avatar).assertIsFocused()

        press(Key.DirectionCenter)
        assertTrue(overlayOpen)
        arrival = 2L
        settle()
        overlayOpen = false
        settle()
        capsule(0).assertIsFocused()
    }

    @Test
    fun shelfFocusDoesNotRecomposeBand() {
        val counts = mutableMapOf<String, Int>()
        val viewModel = viewModel()
        setHome {
            CompositionLocalProvider(LocalRecomposeProbe provides { name -> counts.merge(name, 1, Int::plus) }) {
                Home(viewModel)
            }
        }
        counts.clear()
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        assertTrue("shelf recomposed: $counts", (counts["shelf"] ?: 0) > 0)
        assertEquals("band recomposed: $counts", 0, (counts["band"] ?: 0) + (counts["pill"] ?: 0) + (counts["card"] ?: 0))

        press(Key.DirectionDown)
        counts.clear()
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        assertTrue("cards recomposed: $counts", (counts["card"] ?: 0) > 0)
        assertEquals("shelf recomposed: $counts", 0, counts["shelf"] ?: 0)
    }

    @Test
    fun firstFrameDoesNotComposeTheAppsRow() {
        compose.mainClock.autoAdvance = false
        val viewModel = viewModel()
        compose.setContent { OverwatchTheme { Home(viewModel) } }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag(APPS_ROW_TAG).assertExists()
        compose.onNodeWithTag(appsTileTag("pkg.alpha")).assertDoesNotExist()
        compose.onNodeWithTag(appsTileTag(ALL_APPS_KEY)).assertDoesNotExist()
    }

    @Test
    fun appsRowComposesAfterTheIdleDelayAndKeepsItsHeight() {
        compose.mainClock.autoAdvance = false
        val viewModel = viewModel()
        compose.setContent { OverwatchTheme { Home(viewModel) } }
        compose.mainClock.advanceTimeBy(500)
        val reserved = compose.onNodeWithTag(APPS_ROW_TAG).getBoundsInRoot()
        compose.onNodeWithTag(appsTileTag("pkg.alpha")).assertDoesNotExist()
        compose.mainClock.advanceTimeBy(1_500)
        compose.onNodeWithTag(appsTileTag("pkg.alpha")).assertExists()
        assertEquals(reserved.top, compose.onNodeWithTag(APPS_ROW_TAG).getBoundsInRoot().top)
        assertEquals(APPS_ROW_HEIGHT, compose.onNodeWithTag(APPS_ROW_TAG).getBoundsInRoot().height)
        assertEquals(APPS_ROW_HEIGHT, reserved.height)
    }

    @Test
    fun appsRowSitsBelowTheBand() {
        render()
        val expected = UNSLID_BAND_TOP + BAND_ROW_HEIGHT * 2 + 9.dp
        assertEquals(expected.value, compose.onNodeWithTag(APPS_ROW_TAG).getBoundsInRoot().top.value, 0.5f)
    }

    @Test
    fun movingFromWatchLaterToAppsCancelsThePlexLookup() {
        val key = "movie/${"a".repeat(64)}/4"
        val saved = watchLaterCards(mapOf(key to SavedTitle("Movie", NOW)), null, null)
        val lookup = CompletableDeferred<Boolean>()
        var started = false
        val vm = viewModel(watchLater = flowOf(saved), canOpenSaved = {
            started = true
            lookup.await()
        })
        setHome { Home(vm) }
        repeat(3) { press(Key.DirectionDown) }
        card(key).assertIsFocused()
        assertEquals(SLID_ROW_TOP, rowTop(BandRowKind.WATCH_LATER))
        press(Key.DirectionCenter)
        assertTrue(started)
        press(Key.DirectionDown)
        tile("pkg.alpha").assertIsFocused()
        lookup.complete(true)
        settle()
        assertTrue(openedPages.isEmpty())
        press(Key.DirectionUp)
        card(key).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf(Page.Details("4")), openedPages)
    }

    @Test
    fun removingTheLastSavedTitleTransfersFocusToTheRememberedApp() {
        val key = "youtube/abcdefghijk"
        val saved = MutableStateFlow(watchLaterCards(mapOf(key to SavedTitle("Video", NOW)), null, null))
        val vm = viewModel(watchLater = saved)
        setHome { Home(vm) }
        repeat(4) { press(Key.DirectionDown) }
        press(Key.DirectionRight)
        tile("pkg.bravo").assertIsFocused()
        press(Key.DirectionUp)
        card(key).assertIsFocused()
        saved.value = emptyList()
        settle()
        compose.onNodeWithTag(bandRowTag(BandRowKind.WATCH_LATER)).assertDoesNotExist()
        tile("pkg.bravo").assertIsFocused()
    }

    @Test
    fun appsBetweenCardRowsRemembersItsTileAndEachRowSlidesToTheTop() {
        rows.value = HomeRows(
            listOf(BandRowKind.RECOMMENDED, BandRowKind.APPS, BandRowKind.WHATS_NEW, BandRowKind.WATCH_LATER),
        )
        render()
        press(Key.DirectionDown)
        card("plex:old").assertIsFocused()
        assertEquals(SLID_ROW_TOP, rowTop(BandRowKind.RECOMMENDED))
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        tile("pkg.bravo").assertIsFocused()
        assertEquals(SLID_ROW_TOP, compose.onNodeWithTag(APPS_ROW_TAG).getBoundsInRoot().top)
        press(Key.DirectionDown)
        card(videoKey).assertIsFocused()
        assertEquals(SLID_ROW_TOP, rowTop(BandRowKind.WHATS_NEW))
        press(Key.DirectionDown)
        card(videoKey).assertIsFocused()
        press(Key.DirectionUp)
        tile("pkg.bravo").assertIsFocused()
        press(Key.DirectionUp)
        card("plex:old").assertIsFocused()
        press(Key.DirectionUp)
        capsule(0).assertIsFocused()
    }

    @Test
    fun appsFirstSkipsHiddenRowsAndReturnsToTheSelectedCapsule() {
        rows.value = HomeRows().move(BandRowKind.APPS, -3).show(BandRowKind.WHATS_NEW, false)
        render()
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        tile("pkg.alpha").assertIsFocused()
        assertEquals(SLID_ROW_TOP, compose.onNodeWithTag(APPS_ROW_TAG).getBoundsInRoot().top)
        press(Key.DirectionDown)
        card("plex:old").assertIsFocused()
        assertEquals(SLID_ROW_TOP, rowTop(BandRowKind.RECOMMENDED))
        repeat(2) { press(Key.DirectionUp) }
        capsule(1).assertIsFocused()
    }

    @Test
    fun hidingTheFocusedRowRecoversToItsNeighborThenToRecentWithNoRows() {
        rows.value = HomeRows().show(BandRowKind.WHATS_NEW, false)
        render()
        val shelfTop = capsule(0).getBoundsInRoot().top
        repeat(2) { press(Key.DirectionDown) }
        tile("pkg.alpha").assertIsFocused()
        rows.value = rows.value.show(BandRowKind.APPS, false)
        settle()
        compose.onNodeWithTag(APPS_ROW_TAG).assertDoesNotExist()
        card("plex:old").assertIsFocused()
        press(Key.DirectionDown)
        card("plex:old").assertIsFocused()
        rows.value = rows.value.show(BandRowKind.RECOMMENDED, false)
        settle()
        capsule(0).assertIsFocused()
        press(Key.DirectionDown)
        capsule(0).assertIsFocused()
        assertEquals(shelfTop, capsule(0).getBoundsInRoot().top)
    }

    @Test
    fun hidingTheMiddleRowRestoresTheAppsTileThenTheSelectedRecentCapsule() {
        render()
        press(Key.DirectionRight)
        repeat(3) { press(Key.DirectionDown) }
        press(Key.DirectionRight)
        tile("pkg.bravo").assertIsFocused()
        press(Key.DirectionUp)
        card("plex:old").assertIsFocused()

        rows.value = rows.value.show(BandRowKind.RECOMMENDED, false)
        settle()
        tile("pkg.bravo").assertIsFocused()

        rows.value = rows.value.show(BandRowKind.WHATS_NEW, false).show(BandRowKind.APPS, false)
        settle()
        capsule(1).assertIsFocused()
    }

    @Test
    fun downFromACardReachesTheRowAndKeepsTheSlide() {
        render()
        repeat(3) { press(Key.DirectionDown) }
        tile("pkg.alpha").assertIsFocused()
        assertEquals(SLID_ROW_TOP, rowTop(BandRowKind.RECOMMENDED))
    }

    @Test
    fun largeUiKeepsTheFocusedAppsRowAboveTheFooter() {
        val viewModel = viewModel()
        setHome { LauncherDisplay(DisplaySettings(uiScale = 110, autoUiScale = false)) { WithFooter { Home(viewModel) } } }
        repeat(3) { press(Key.DirectionDown) }
        tile("pkg.alpha").assertIsFocused()
        val apps = compose.onNodeWithTag(APPS_ROW_TAG).fetchSemanticsNode().boundsInRoot
        val footer = compose.onNodeWithTag(FOOTER_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("Apps end at ${apps.bottom}, footer starts at ${footer.top}", apps.bottom <= footer.top + 1f)
    }

    @Test
    fun downFromTheShelfWithNoRowsReachesTheAppsRow() {
        val viewModel = viewModel(
            recent = flowOf(emptyList()),
            videos = flowOf(emptyList()),
            unwatched = emptyList(),
            games = emptyList(),
        )
        setHome { Home(viewModel) }
        compose.onNodeWithTag(LOWER_BAND_TAG).assertExists()
        BandRowKind.entries.forEach { compose.onNodeWithTag(bandRowTag(it)).assertDoesNotExist() }
        press(Key.DirectionDown)
        tile("pkg.alpha").assertIsFocused()
        press(Key.DirectionUp)
        capsule(0).assertIsFocused()
    }

    @Test
    fun upFromTheAppsRowReturnsToTheLastRowsRememberedCard() {
        render()
        repeat(2) { press(Key.DirectionDown) }
        press(Key.DirectionRight)
        card("game:${backToIt.key}").assertIsFocused()
        press(Key.DirectionDown)
        tile("pkg.alpha").assertIsFocused()
        press(Key.DirectionUp)
        card("game:${backToIt.key}").assertIsFocused()
    }

    @Test
    fun theRowStopsAtItsEnds() {
        render()
        repeat(3) { press(Key.DirectionDown) }
        press(Key.DirectionLeft)
        tile("pkg.alpha").assertIsFocused()
        assertEquals(listOf<ShellEvent>(ShellEvent.OpenMenu), shellEvents)
        repeat(4) { press(Key.DirectionRight) }
        tile(ALL_APPS_KEY).assertIsFocused()
        press(Key.DirectionRight)
        tile(ALL_APPS_KEY).assertIsFocused()
        press(Key.DirectionDown)
        tile(ALL_APPS_KEY).assertIsFocused()
    }

    @Test
    fun aRowWiderThanTheScreenStartsOnItsFirstTile() {
        val many = ('a'..'l').map { LaunchableApp("pkg.app$it", "$it.Main", "App $it", isLeanback = true) }
        val viewModel = viewModel(appsFlow = MutableStateFlow(many))
        setHome { Home(viewModel) }
        repeat(3) { press(Key.DirectionDown) }
        tile("pkg.appa").assertIsFocused()
        press(Key.DirectionRight)
        tile("pkg.appb").assertIsFocused()
        press(Key.DirectionRight)
        tile("pkg.appc").assertIsFocused()
        press(Key.DirectionLeft)
        tile("pkg.appb").assertIsFocused()
    }

    @Test
    fun focusStaysInTheRowWhenTheFocusedAppDisappears() {
        val appsFlow = MutableStateFlow<List<LaunchableApp>?>(apps)
        val viewModel = viewModel(appsFlow = appsFlow)
        setHome { Home(viewModel) }
        repeat(3) { press(Key.DirectionDown) }
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        tile("pkg.charlie").assertIsFocused()

        appsFlow.value = apps.filter { it.packageName != "pkg.charlie" }
        settle()
        tile("pkg.charlie").assertDoesNotExist()
        val focusedTags = compose.onAllNodes(isFocused()).fetchSemanticsNodes()
            .mapNotNull { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag) }
        assertTrue("focus left the row: $focusedTags", focusedTags.any { it.startsWith("apps-tile-") })
    }

    @Test
    fun backFromTheRowReturnsToTheShelf() {
        render()
        repeat(3) { press(Key.DirectionDown) }
        tile("pkg.alpha").assertIsFocused()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        capsule(0).assertIsFocused()
        assertEquals(UNSLID_BAND_TOP, bandTop())
    }

    @Test
    fun okOnATileLaunchesItWithoutResettingTheShelf() {
        render()
        repeat(3) { press(Key.DirectionDown) }
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf("pkg.bravo"), launchedPackages)
        tile("pkg.bravo").assertIsFocused()
    }

    @Test
    fun okOnAllAppsOpensTheAppsPage() {
        render()
        repeat(3) { press(Key.DirectionDown) }
        repeat(4) { press(Key.DirectionRight) }
        press(Key.DirectionCenter)
        assertEquals(listOf<ShellEvent>(ShellEvent.Choose(MenuItem.APPS)), shellEvents)
    }

    @Test
    fun rowRestoresItsTileByKeyAfterTheOrderChanges() {
        render()
        repeat(3) { press(Key.DirectionDown) }
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        tile("pkg.charlie").assertIsFocused()

        statsFlow.value = statsFlow.value + LaunchStat("owner", "app:pkg.delta", NOW, 9)
        settle()
        press(Key.DirectionUp)
        press(Key.DirectionDown)
        tile("pkg.charlie").assertIsFocused()
    }

    private fun tile(key: String): SemanticsNodeInteraction = compose.onNodeWithTag(appsTileTag(key))

    private fun clickCard(key: String) {
        card(key).requestFocus()
        settle()
        card(key).assertIsFocused()
        press(Key.DirectionCenter)
    }

    private fun card(key: String): SemanticsNodeInteraction = compose.onNodeWithTag(bandCardTag(key))

    private fun rowTop(kind: BandRowKind): Dp = compose.onNodeWithTag(bandRowTag(kind)).getBoundsInRoot().top

    private fun capsule(index: Int): SemanticsNodeInteraction = compose.onAllNodes(hasClickAction())[index]

    private fun bandTop(): Dp = compose.onNodeWithTag(LOWER_BAND_TAG).getBoundsInRoot().top

    private fun viewModel(
        recent: Flow<List<PlexItem>> = flowOf(listOf(recentMovie("m1"), recentEpisode("e1", "show-1"))),
        videos: Flow<List<YouTubeVideo>> = flowOf(listOf(video)),
        appsFlow: MutableStateFlow<List<LaunchableApp>?> = MutableStateFlow(apps),
        unwatched: List<PlexItem> = listOf(oldMovie),
        games: List<GameEntry> = listOf(backToIt),
        watchLater: Flow<List<BandCard>> = flowOf(emptyList()),
        canOpenSaved: suspend () -> Boolean = { true },
        bandTick: Flow<Unit> = flowOf(Unit),
        themed: ThemedRows? = null,
    ) = HomeViewModel(
        apps = appsFlow,
        launchStats = statsFlow,
        appPrefs = flowOf(emptyList()),
        weather = MutableStateFlow(WeatherState(null, null, TemperatureUnit.CELSIUS)),
        lowEffects = flowOf(false),
        launchApp = { launchedPackages += it.packageName; LaunchResult.Started },
        refreshWeather = {},
        zone = { ZoneOffset.UTC },
        openPage = { openedPages += it },
        now = { NOW },
        games = flowOf(games),
        videos = videos,
        playVideo = { played += it.videoId; VideoLaunch.Started },
        computeDispatcher = Dispatchers.Unconfined,
        recent = recent,
        unwatched = flowOf(unwatched),
        bandTick = bandTick,
        themed = themed,
        homeRows = rows,
        watchLater = watchLater,
        canOpenSaved = { canOpenSaved() },
    )

    private fun render() {
        val viewModel = viewModel()
        setHome { Home(viewModel) }
    }

    private val imageLoader by lazy { ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build() }

    @androidx.compose.runtime.Composable
    private fun Home(viewModel: HomeViewModel, profile: Profile? = null) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val backdropLoader = remember { BackdropArtLoader(context, imageLoader, worker = Dispatchers.Unconfined) }
        HomeScreen(
            viewModel = viewModel,
            network = MutableStateFlow(NetworkKind.WIFI),
            imageLoader = imageLoader,
            backdropLoader = backdropLoader,
            overlayOpen = overlayOpen,
            onShellEvent = { shellEvents += it },
            profile = profile,
            onOpenProfiles = { overlayOpen = true },
            recentRequests = homePresses,
        )
    }

    private fun setHome(content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent { OverwatchTheme { content() } }
        settle()
        capsule(0).assertIsFocused()
    }

    private fun pressHome() {
        assertTrue(homePresses.tryEmit(Unit))
        settle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    private fun settle() {
        repeat(6) {
            compose.mainClock.advanceTimeBy(250)
            compose.waitForIdle()
        }
    }

    @Test
    fun theFooterFollowsTheShelfAndTheBandCards() {
        statsFlow.value = stats + LaunchStat("owner", videoKey, NOW, 1)
        val viewModel = viewModel()
        setHome { WithFooter { Home(viewModel) } }
        compose.onNodeWithText("SEARCH").assertExists()
        compose.onNodeWithText("PLAY").assertExists()
        compose.onNodeWithText("OPTIONS").assertExists()
        compose.onNodeWithText("BACK").assertDoesNotExist()

        press(Key.DirectionDown)
        card(videoKey).assertIsFocused()
        compose.onNodeWithText("OPEN").assertExists()
        compose.onNodeWithText("BACK").assertExists()
    }

    private val themeSubjects = MOVIE_THEMES.take(2).map { RowSubject.Theme(it) }
    private var themedClock = NOW

    private fun themedRows(
        shuffled: MutableList<List<String>> = mutableListOf(),
        all: suspend () -> List<PlexItem> = { listOf(plexItem("1")) },
    ) = ThemedRows(
        viewer = flowOf(PlexViewer(OWNER_PROFILE, "server", null, true)),
        builtInPlayer = flowOf(true),
        choose = { _, request ->
            val subject = themeSubjects[if (request.previous.isEmpty()) 0 else 1]
            listOf(ThemedRow(subject, listOf(plexItem("${subject.id.key}-1"), plexItem("${subject.id.key}-2"))))
        },
        all = { _, _, _ -> all() },
        play = { _, movies -> shuffled.add(movies.map { it.ratingKey }) },
        library = { emptyList() },
        mayBeStreaming = { false },
        now = { themedClock },
        zone = { ZoneOffset.UTC },
    )

    @Test
    fun aThemedRowSitsBetweenTheOthersAndOpensOrShuffles() {
        val shuffled = mutableListOf<List<String>>()
        val viewModel = viewModel(themed = themedRows(shuffled))
        setHome { Home(viewModel) }
        val id = themeSubjects.first().id
        press(Key.DirectionDown)
        card(videoKey).assertIsFocused()
        press(Key.DirectionDown)
        card(shuffleKey(id)).assertIsFocused()
        assertEquals(SLID_ROW_TOP, compose.onNodeWithTag(bandRowTag(id)).getBoundsInRoot().top)
        press(Key.DirectionCenter)
        assertEquals(listOf(listOf("1")), shuffled)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf<Page>(Page.Details("${id.key}-1")), openedPages)
        press(Key.DirectionDown)
        card("plex:old").assertIsFocused()
        press(Key.DirectionUp)
        card("plex:${id.key}-1").assertIsFocused()
    }

    @Test
    fun aThemedRowWaitsForTheSelectionToLeaveTheRowsBeforeItChanges() {
        val tick = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }
        val viewModel = viewModel(bandTick = tick, themed = themedRows())
        setHome { Home(viewModel) }
        val (first, second) = themeSubjects.map { it.id }
        repeat(2) { press(Key.DirectionDown) }
        card(shuffleKey(first)).assertIsFocused()

        themedClock += 3_600_000L
        tick.tryEmit(Unit)
        settle()
        card(shuffleKey(first)).assertIsFocused()

        repeat(2) { press(Key.DirectionUp) }
        capsule(0).assertIsFocused()
        compose.onNodeWithTag(bandRowTag(first)).assertDoesNotExist()
        compose.onNodeWithTag(bandRowTag(second)).assertExists()
    }

    @Test
    fun shuffleDoesNotStartAfterHomeIsLeft() {
        val shuffled = mutableListOf<List<String>>()
        val titles = kotlinx.coroutines.CompletableDeferred<List<PlexItem>>()
        val viewModel = viewModel(themed = themedRows(shuffled) { titles.await() })
        var onHome by mutableStateOf(true)
        setHome { if (onHome) Home(viewModel) }
        repeat(2) { press(Key.DirectionDown) }
        press(Key.DirectionCenter)
        onHome = false
        settle()
        titles.complete(listOf(plexItem("1")))
        settle()
        assertTrue(shuffled.isEmpty())
    }
}
