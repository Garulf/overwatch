package com.garulf.overwatch.games.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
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
import coil3.size.Size
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.StreamTarget
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.gamestream.HostAppArt
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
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
    private val requested = Collections.synchronizedList(mutableListOf<Any>())
    private val sizes = Collections.synchronizedList(mutableListOf<Pair<Any, Size>>())

    @Before
    fun forgetWhatWasLearned() = wideArtMemory.clear()

    @Test
    fun theStagesGoHeroThenCapsuleThenHeader() {
        assertEquals(
            listOf(SteamArtKind.TILE_HERO, SteamArtKind.CAPSULE_WIDE, SteamArtKind.HEADER),
            wideStages(7).map { it.picture.kind },
        )
        assertEquals(listOf(SteamArtKind.LOGO, null, null), wideStages(7).map { it.logo?.kind })
    }

    @Test
    fun aServedHeroIsAllItAsks() {
        show(matched, serves = { true })
        assertEquals(listOf(SteamArt(1145360, SteamArtKind.TILE_HERO), SteamArt(1145360, SteamArtKind.LOGO)), requested.filterIsInstance<SteamArt>())
    }

    @Test
    fun aMissingHeroFallsToTheCapsuleThenTheHeaderThenTheHostPortrait() {
        show(matched, serves = { it is HostAppArt })
        val kinds = requested.filterIsInstance<SteamArt>().map { it.kind }
        assertTrue(kinds.toString(), kinds.containsAll(listOf(SteamArtKind.TILE_HERO, SteamArtKind.CAPSULE_WIDE, SteamArtKind.HEADER)))
        assertTrue(requested.any { it is HostAppArt })
        assertTrue(kinds.indexOf(SteamArtKind.TILE_HERO) < kinds.indexOf(SteamArtKind.CAPSULE_WIDE))
        assertTrue(kinds.indexOf(SteamArtKind.CAPSULE_WIDE) < kinds.indexOf(SteamArtKind.HEADER))
    }

    @Test
    fun anUnmatchedAppNeverAsksSteam() {
        show(unmatched, serves = { true })
        assertTrue(requested.none { it is SteamArt })
        assertTrue(requested.any { it is HostAppArt })
    }

    @Test
    fun theBlurredCopyIsDecodedAtAFewPixels() {
        show(unmatched, serves = { true })
        assertTrue(sizes.toString(), sizes.any { (data, size) -> data is HostAppArt && size == Size(32, 32) })
    }

    @Test
    fun aMissingHeroIsNotAskedAgainWhenTheTileComesBack() {
        show(matched, serves = { it is HostAppArt })
        comeBack()
        assertTrue(requested.filterIsInstance<SteamArt>().none { it.kind == SteamArtKind.TILE_HERO || it.kind == SteamArtKind.CAPSULE_WIDE || it.kind == SteamArtKind.HEADER })
    }

    @Test
    fun aMissingLogoShowsTheTitleAndIsNotAskedAgain() {
        show(matched, serves = { it !is SteamArt || it.kind != SteamArtKind.LOGO })
        assertEquals(2, compose.onAllNodesWithText("Hades").fetchSemanticsNodes().size)
        comeBack()
        assertTrue(requested.filterIsInstance<SteamArt>().none { it.kind == SteamArtKind.LOGO })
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

    private fun show(entry: GameEntry, serves: (Any) -> Boolean) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val loader = ImageLoader.Builder(context)
            .coroutineContext(Dispatchers.Unconfined)
            .components {
                add(recording<SteamArt>(requested, sizes, serves), SteamArt::class)
                add(recording<HostAppArt>(requested, sizes, serves), HostAppArt::class)
            }
            .build()
        compose.setContent { if (onScreen.value) Box(Modifier.size(460.dp, 215.dp)) { WideGameArt(entry, "host", loader) } }
        repeat(4) {
            compose.waitForIdle()
            Thread.sleep(50)
        }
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
