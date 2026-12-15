package com.garulf.overwatch.games.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.Options
import com.garulf.overwatch.apps.AppArtKey
import com.garulf.overwatch.apps.ArtKind
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.NativeGame
import com.garulf.overwatch.games.SteamGridArt
import com.garulf.overwatch.games.StreamTarget
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.gamestream.HostAppArt
import com.garulf.overwatch.home.CapsuleStyle
import com.garulf.overwatch.home.GameCapsule
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.ui.theme.OverwatchColors
import java.util.Collections
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class WideGameArtTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val app = HostApp("3", "Hades", false)
    private val matched = GameEntry("hostapp:hades", "Hades", null, app, StreamTarget.PerGame(app), 1145360)
    private val unmatched = matched.copy(artAppId = null)
    private val steamOnly = matched.copy(hostApp = null, target = StreamTarget.None)
    private val requested = Collections.synchronizedList(mutableListOf<Any>())
    private val cover = "https://cdn2.steamgriddb.com/cover.png"
    private val header = "https://cdn2.steamgriddb.com/header.png"
    private val hero = "https://cdn2.steamgriddb.com/hero.png"
    private val logo = "https://cdn2.steamgriddb.com/logo.png"

    @Before
    fun forgetWhatWasLearned() = missingWideArt.clear()

    @Test
    fun theStagesGoHeroThenCapsuleThenHeader() {
        assertEquals(
            listOf(SteamArtKind.TILE_HERO, SteamArtKind.CAPSULE_WIDE, SteamArtKind.HEADER),
            wideStages(7).map { it.picture.kind },
        )
        assertEquals(listOf(SteamArtKind.LOGO, null, null), wideStages(7).map { it.logo?.kind })
    }

    @Test
    fun directStreamsUseTheLandscapeHeaderAlone() {
        show(matched, serves = { true })
        assertEquals(listOf(SteamArt(1145360, SteamArtKind.HEADER)), requested)
        assertTrue(compose.onAllNodesWithText(app.title).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun aHostOnlyShortcutShowsItsNameWithoutLoadingThePortrait() {
        show(unmatched, serves = { true })
        assertTrue(requested.isEmpty())
        assertEquals(1, compose.onAllNodesWithText(app.title).fetchSemanticsNodes().size)
    }

    @Test
    fun aMissingHeaderShowsTheNameAndIsNotRequestedAgain() {
        show(matched, serves = { false })
        assertEquals(listOf(SteamArt(1145360, SteamArtKind.HEADER)), requested)
        assertEquals(1, compose.onAllNodesWithText(app.title).fetchSemanticsNodes().size)
        comeBack()
        assertTrue(requested.isEmpty())
        assertEquals(1, compose.onAllNodesWithText(app.title).fetchSemanticsNodes().size)
    }

    @Test
    fun aSteamOnlyGameStillUsesTheHeroAndLogo() {
        show(steamOnly, serves = { true })
        assertEquals(listOf(SteamArt(1145360, SteamArtKind.TILE_HERO), SteamArt(1145360, SteamArtKind.LOGO)), requested)
    }

    @Test
    fun aMissingHeroFallsToTheCapsuleThenTheHeader() {
        show(steamOnly, serves = { false })
        val pictures = requested.filterIsInstance<SteamArt>().filterNot { it.kind == SteamArtKind.LOGO }
        assertEquals(wideStages(1145360).map { it.picture }, pictures)
        comeBack()
        assertTrue(requested.isEmpty())
    }

    @Test
    fun aMissingLogoShowsTheTitleAndIsNotAskedAgain() {
        show(steamOnly, serves = { it !is SteamArt || it.kind != SteamArtKind.LOGO })
        assertEquals(1, compose.onAllNodesWithText("Hades").fetchSemanticsNodes().size)
        comeBack()
        assertTrue(requested.filterIsInstance<SteamArt>().none { it.kind == SteamArtKind.LOGO })
    }

    @Test
    fun theGamePageNeverUsesTheHostPortraitAsLandscapeArt() {
        val loader = recordingLoader { true }
        compose.setContent { GameHero(unmatched, loader, Modifier.size(460.dp, 215.dp)) }
        settle()
        assertTrue(requested.isEmpty())
        assertEquals(1, compose.onAllNodesWithText(app.title).fetchSemanticsNodes().size)
    }

    @Test
    fun aMatchedGamePageUsesTheSteamHeroAndLogo() {
        val loader = recordingLoader { true }
        compose.setContent { GameHero(matched, loader, Modifier.size(460.dp, 215.dp)) }
        settle()
        assertEquals(listOf(SteamArt(1145360, SteamArtKind.HERO), SteamArt(1145360, SteamArtKind.LOGO)), requested)
    }

    @Test
    fun aShortcutWithGridEnabledGetsAWideHeaderInsteadOfThePortrait() {
        show(unmatched.copy(gridEnabled = true)) { true }
        assertEquals(listOf(SteamGridArt(app.title, GridKind.HEADER)), requested)
        assertTrue(compose.onAllNodesWithText(app.title).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun onlyMissingSteamArtFallsThroughToGrid() {
        show(matched.copy(gridEnabled = true)) { it is SteamGridArt }
        assertEquals(listOf(SteamArt(1145360, SteamArtKind.HEADER), SteamGridArt(app.title, GridKind.HEADER, 1145360)), requested)
    }

    @Test
    fun aShortcutPageRequestsOnlyTheGridHeroAndLogo() {
        val loader = recordingLoader { true }
        compose.setContent { GameHero(unmatched.copy(gridEnabled = true), loader, Modifier.size(460.dp, 215.dp)) }
        settle()
        assertEquals(listOf(SteamGridArt(app.title, GridKind.HERO), SteamGridArt(app.title, GridKind.LOGO)), requested)
    }

    @Test
    fun aFailedGridLogoKeepsThePageTitle() {
        val loader = recordingLoader { it is SteamGridArt && it.kind == GridKind.HERO }
        compose.setContent { GameHero(matched.copy(gridEnabled = true), loader, Modifier.size(460.dp, 215.dp)) }
        settle()
        assertEquals(1, compose.onAllNodesWithText(app.title).fetchSemanticsNodes().size)
        assertTrue(requested.contains(SteamGridArt(app.title, GridKind.HERO, 1145360)))
        assertTrue(requested.contains(SteamGridArt(app.title, GridKind.LOGO, 1145360)))
    }

    @Test
    fun aFailedCustomCoverFallsBackToTheHostAndChangingItRetriesInPlace() {
        val missing = "https://cdn2.steamgriddb.com/missing.png"
        val chosen = mutableStateOf(missing)
        val loader = recordingLoader { it.toString() != missing }
        compose.setContent {
            val choices = mapOf(matched.key to mapOf(GridKind.COVER to chosen.value, GridKind.HEADER to header))
            CompositionLocalProvider(LocalArtwork provides choices) {
                GameCapsuleArt(matched, loader, Modifier.size(100.dp, 150.dp), hostId = "host")
            }
        }
        settle()
        assertEquals(missing, requested.first().toString())
        assertEquals(HostAppArt("host", app.appId), requested.last())
        requested.clear()
        chosen.value = cover
        settle()
        assertEquals(cover, requested.single().toString())
    }

    @Test
    fun aChosenHeaderStandsAloneAndClearingItRestoresTheSteamHeroWithChosenLogo() {
        val loader = recordingLoader { true }
        val choices = mutableStateOf(mapOf(GridKind.HEADER to header, GridKind.LOGO to logo))
        compose.setContent {
            CompositionLocalProvider(LocalArtwork provides mapOf(steamOnly.key to choices.value)) {
                Box(Modifier.size(460.dp, 215.dp)) { WideGameArt(steamOnly, loader) }
            }
        }
        settle()
        assertEquals(header, requested.single().toString())
        requested.clear()
        choices.value = mapOf(GridKind.LOGO to logo)
        settle()
        assertEquals(SteamArt(1145360, SteamArtKind.TILE_HERO), requested.first())
        assertEquals(logo, requested.last().toString())
    }

    @Test
    fun aMissingCustomLogoStillTriesSteamAndGridWithoutReplacingTheChosenHero() {
        val loader = recordingLoader { it.toString() == hero || it is SteamGridArt }
        val choices = mapOf(matched.key to mapOf(GridKind.HERO to hero, GridKind.LOGO to logo))
        compose.setContent {
            CompositionLocalProvider(LocalArtwork provides choices) {
                GameHero(matched.copy(gridEnabled = true), loader, Modifier.size(460.dp, 215.dp))
            }
        }
        settle()
        assertEquals(listOf(hero, logo), requested.filterIsInstance<Uri>().map { it.toString() })
        assertEquals(listOf(SteamArt(1145360, SteamArtKind.LOGO)), requested.filterIsInstance<SteamArt>())
        assertEquals(listOf(SteamGridArt(app.title, GridKind.LOGO, 1145360)), requested.filterIsInstance<SteamGridArt>())
    }

    @Test
    fun aNativeGameFallsBackFromItsChosenLogoToGridThenTheAppBanner() {
        val game = NativeGame(LaunchableApp("local.portal", "Main", "Portal 2", true, isGame = true))
        val loader = recordingLoader { it.toString() == hero || it is AppArtKey }
        val choices = mapOf(game.key to mapOf(GridKind.HERO to hero, GridKind.LOGO to logo))
        compose.setContent {
            CompositionLocalProvider(LocalArtwork provides choices) {
                AndroidGameHero(game, loader, Modifier.size(460.dp, 215.dp))
            }
        }
        settle()
        assertEquals(listOf(hero, logo), requested.filterIsInstance<Uri>().map { it.toString() })
        assertEquals(listOf(SteamGridArt(game.title, GridKind.LOGO)), requested.filterIsInstance<SteamGridArt>())
        assertEquals(game.app.artKey(ArtKind.BANNER), requested.last())
    }

    private val onScreen = mutableStateOf(true)

    private fun comeBack() {
        onScreen.value = false
        compose.waitForIdle()
        requested.clear()
        onScreen.value = true
        settle()
    }

    private fun settle() {
        repeat(4) {
            compose.waitForIdle()
            Thread.sleep(50)
        }
    }

    private fun recordingLoader(serves: (Any) -> Boolean): ImageLoader {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        return ImageLoader.Builder(context)
            .coroutineContext(Dispatchers.Unconfined)
            .components {
                add(recording<Uri>(requested, serves), Uri::class)
                add(recording<AppArtKey>(requested, serves), AppArtKey::class)
                add(recording<SteamGridArt>(requested, serves), SteamGridArt::class)
                add(recording<SteamArt>(requested, serves), SteamArt::class)
                add(recording<HostAppArt>(requested, serves), HostAppArt::class)
            }
            .build()
    }

    private fun show(entry: GameEntry, serves: (Any) -> Boolean) {
        val loader = recordingLoader(serves)
        val style = CapsuleStyle(460.dp, 215.dp, hero = true, focused = false, tint = OverwatchColors.Pill)
        compose.setContent {
            if (onScreen.value) GameCapsule(entry, "host", style, loader, onClick = {})
        }
        settle()
    }
}

private fun <T : Any> recording(requested: MutableList<Any>, serves: (Any) -> Boolean): Fetcher.Factory<T> =
    object : Fetcher.Factory<T> {
        override fun create(data: T, options: Options, imageLoader: ImageLoader): Fetcher = Fetcher {
            requested += data
            if (!serves(data)) throw NoSuchElementException("not served")
            ImageFetchResult(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).asImage(), false, DataSource.MEMORY)
        }
    }
