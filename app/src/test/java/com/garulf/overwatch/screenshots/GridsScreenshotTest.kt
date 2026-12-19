package com.garulf.overwatch.screenshots

import android.app.Application
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.apps.ui.AppsScreen
import com.garulf.overwatch.apps.ui.AppsViewModel
import com.garulf.overwatch.plex.PlexBrowser
import com.garulf.overwatch.plex.PlexCollection
import com.garulf.overwatch.plex.PlexDiscovery
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexSection
import com.garulf.overwatch.plex.PlexShelf
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.plex.ui.FakePlexLibrary
import com.garulf.overwatch.plex.ui.LibraryScreen
import com.garulf.overwatch.plex.ui.LibraryViewModel
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.settings.ui.SettingsCategory
import com.garulf.overwatch.settings.ui.SettingsScreen
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.ui.footer.WithFooter
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val HOUR = 3_600_000L
private const val MINUTE = 60_000L
private val NOW = System.currentTimeMillis()
private const val OUT_DIR = "build/outputs/roborazzi"

/** Renders Apps, Movies, TV Shows and Settings at 1920x1080 with code-drawn art; writes PNGs only. */
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class GridsScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val palette = listOf(0xFF4FB8D8, 0xFF8A6A3C, 0xFF2E6E5A, 0xFFC9A227, 0xFF7A3C4F, 0xFF3C4F7A, 0xFF5C4A8C, 0xFF6B5A44)
        .map { it.toInt() }
    private val appNames = listOf(
        "ADB Auto-Enable", "Crossy Road", "Moonlight", "Netflix", "Perch", "Google Play Games", "Play Store",
        "Plex", "Projectivy", "Settings", "Termux", "Termux:Boot", "tvkeys", "YouTube", "YouTube Music",
    )
    private val apps = appNames.mapIndexed { i, label -> LaunchableApp("pkg.$i", "$i.Main", label, isLeanback = true) }

    private val art = FakeArtBook(
        banners = apps.associate { it.packageName to FakeArt(palette[apps.indexOf(it) % palette.size], it.label.uppercase()) },
        icons = apps.associate { it.packageName to FakeArt(palette[(apps.indexOf(it) + 3) % palette.size], it.label.take(2)) },
        plex = (1..30).flatMap { n ->
            listOf(
                "/poster/$n" to FakeArt(palette[n % palette.size], "TITLE $n"),
                "/art/$n" to FakeArt(palette[(n + 2) % palette.size], "TITLE $n"),
            )
        }.toMap(),
    )

    @Test
    fun apps() {
        val order = MutableStateFlow(AppOrder.A_TO_Z)
        val viewModel = AppsViewModel(
            apps = MutableStateFlow(apps),
            launchStats = flowOf(emptyList()),
            appPrefs = flowOf(emptyList()),
            storedOrder = order,
            saveOrder = { order.value = it },
            savePrefs = {},
            launchApp = { LaunchResult.Started },
            profileId = "owner",
        )
        render { AppsScreen(viewModel, fakeImageLoader(context(), art), overlayOpen = false, onOpenMenu = {}) }
        focusClickable(0)
        capture("grid-apps")
    }

    @Test
    fun movies() = library(PlexKind.MOVIE, "grid-movies")

    @Test
    fun shows() = library(PlexKind.SHOW, "grid-shows")

    @Test
    fun moviesPosterFocused() = library(PlexKind.MOVIE, "grid-movies-poster", focusPoster = true)

    @Test
    fun signedOut() {
        val library = FakePlexLibrary().apply { status.value = PlexStatus.SignedOut }
        val model = LibraryViewModel(PlexKind.MOVIE, ProfileId("owner"), library)
        render { LibraryScreen(PlexKind.MOVIE, model, fakeImageLoader(context(), art), false, {}, {}, {}) }
        capture("grid-plex-sign-in")
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun builtInBrowser() {
        val profile = ProfileId("owner")
        val movies = (1..24).map { media(it, PlexKind.MOVIE) }
        val library = FakePlexLibrary().apply {
            libraryItems.value = movies
            continueItems.value = listOf(media(25, PlexKind.MOVIE, offsetMs = 25 * MINUTE))
        }
        val browser = PlexBrowser(
            flowOf(true), flowOf(PlexViewer(profile, "test", "viewer", false)),
            discover = {
                PlexDiscovery(
                    listOf(PlexSection("1", PlexKind.MOVIE, "Films")),
                    listOf(PlexShelf("new", "New releases", movies)),
                )
            },
            collections = { listOf("Adventure", "Mystery", "Drama").mapIndexed { i, title ->
                PlexCollection("${i + 1}", title, "/poster/${i + 1}", "Films")
            } },
            contents = { _, _ -> movies.take(5) },
            history = flowOf(movies.take(8)),
            refreshHistory = {},
        )
        val model = LibraryViewModel(PlexKind.MOVIE, profile, library, kotlinx.coroutines.Dispatchers.Unconfined, browser = browser)
        render { LibraryScreen(PlexKind.MOVIE, model, fakeImageLoader(context(), art), false, {}, {}, {}) }
        capture("plex-recommended")
        for (tab in listOf("Library", "Recently played", "Collections")) {
            compose.onNodeWithText(tab.uppercase()).requestFocus()
            settle()
            capture("plex-${tab.lowercase().replace(' ', '-')}")
        }
        compose.onNodeWithTag("collection-1").performClick()
        settle()
        capture("plex-collection")
    }

    @Test
    fun settings() {
        val actions = SettingsActions(
            setUnit = {}, setLocation = {}, setLowEffects = {}, searchPlaces = { emptyList() },
            unhide = {}, launchSettings = {}, openMenu = {},
        )
        render {
            SettingsScreen(
                settings = LauncherSettings(null, TemperatureUnit.CELSIUS, lowEffects = false),
                hiddenApps = emptyList(),
                imageLoader = fakeImageLoader(context(), art),
                actions = actions,
                initialCategory = SettingsCategory.HOME_ROWS,
            )
        }
        focusClickable(SettingsCategory.HOME_ROWS.ordinal)
        capture("settings-home-rows")
    }

    private fun library(kind: PlexKind, name: String, focusPoster: Boolean = false) {
        val items = (1..24).map { media(it, kind) }
        val continuing = if (kind == PlexKind.SHOW) {
            (25..27).map { media(it, PlexKind.EPISODE, show = "Show $it", offsetMs = 20 * MINUTE) }
        } else {
            (25..27).map { media(it, PlexKind.MOVIE, offsetMs = 40 * MINUTE) }
        }
        val library = FakePlexLibrary().apply {
            libraryItems.value = items
            continueItems.value = continuing
        }
        val viewModel = LibraryViewModel(kind, ProfileId("owner"), library, sortDispatcher = kotlinx.coroutines.Dispatchers.Unconfined)
        render {
            LibraryScreen(kind, viewModel, fakeImageLoader(context(), art), overlayOpen = false, onOpenMenu = {}, onOpenPage = {}, onSignIn = {})
        }
        focusClickable(if (focusPoster) 3 else 0)
        capture(name)
    }

    private fun media(n: Int, kind: PlexKind, show: String? = null, offsetMs: Long = 0) = PlexItem(
        ratingKey = "$n", kind = kind, title = "Title $n", titleSort = null, year = 2024, summary = null,
        thumb = "/poster/$n", art = "/art/$n", durationMs = 116 * MINUTE, addedAt = NOW - n * HOUR,
        sectionKey = "1", parentRatingKey = null, grandparentRatingKey = show?.let { "g$n" }, parentTitle = null,
        grandparentTitle = show, grandparentThumb = show?.let { "/poster/$n" }, grandparentArt = show?.let { "/art/$n" },
        index = if (show != null) 4 else null, parentIndex = if (show != null) 2 else null,
        leafCount = if (kind == PlexKind.SHOW) 10 else null, childCount = if (kind == PlexKind.SHOW) 2 else null,
        resolution = null, viewOffsetMs = offsetMs, viewCount = 0, lastViewedAt = if (offsetMs > 0) NOW - n * HOUR else null,
        viewedLeafCount = if (kind == PlexKind.SHOW) 0 else null,
    )

    private fun context() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun render(content: @androidx.compose.runtime.Composable () -> Unit) {
        leaveTouchMode()
        compose.setContent { OverwatchTheme { WithFooter { Box(Modifier.fillMaxSize().background(OverwatchColors.Background)) { content() } } } }
        settle()
    }

    @OptIn(ExperimentalTestApi::class)
    private fun focusClickable(index: Int) {
        compose.onAllNodes(hasClickAction())[index].requestFocus()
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
