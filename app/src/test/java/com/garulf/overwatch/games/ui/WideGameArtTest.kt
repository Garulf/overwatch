package com.garulf.overwatch.games.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.Options
import coil3.size.Dimension
import coil3.size.Size
import com.garulf.overwatch.games.GameEntry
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
    private val sizes = Collections.synchronizedList(mutableListOf<Pair<Any, Size>>())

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
    fun theGamePageRequestsTheHostCoverAtDisplaySize() {
        val cover = HostAppArt("host", "42")
        val loader = recordingLoader { true }
        compose.setContent {
            HostHero("Super Smash Bros. Ultimate", cover, loader, Modifier.size(460.dp, 215.dp))
        }
        settle()
        val (model, size) = sizes.single()
        assertEquals(cover, model)
        assertEquals(with(compose.density) { 183.dp.roundToPx() }, (size.height as Dimension.Pixels).px)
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
                add(recording<SteamArt>(requested, sizes, serves), SteamArt::class)
                add(recording<HostAppArt>(requested, sizes, serves), HostAppArt::class)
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

private fun <T : Any> recording(requested: MutableList<Any>, sizes: MutableList<Pair<Any, Size>>, serves: (Any) -> Boolean): Fetcher.Factory<T> =
    object : Fetcher.Factory<T> {
        override fun create(data: T, options: Options, imageLoader: ImageLoader): Fetcher = Fetcher {
            requested += data
            sizes += data to options.size
            if (!serves(data)) throw NoSuchElementException("not served")
            ImageFetchResult(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).asImage(), false, DataSource.MEMORY)
        }
    }
