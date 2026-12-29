package com.garulf.overwatch.next.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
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
import com.garulf.overwatch.games.ui.missingWideArt
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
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
class NextGameArtTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val capsule = SteamArt(7, SteamArtKind.CAPSULE_WIDE)
    private val hero = SteamArt(7, SteamArtKind.TILE_HERO)
    private val logo = SteamArt(7, SteamArtKind.LOGO)
    private val header = SteamArt(7, SteamArtKind.HEADER)

    @Before
    fun forgetWhatWasLearned() = missingWideArt.clear()

    @Test
    fun artShapedLikeTheCardComesFirst() {
        assertEquals(
            listOf(GameArtStage.Capsule(capsule), GameArtStage.Hero(hero, listOf(logo)), GameArtStage.Header(header), GameArtStage.Header("grid")),
            gameArtStages(7, ownHeader = null, ownLogo = null, grid = "grid"),
        )
    }

    @Test
    fun chosenArtworkComesBeforeSteams() {
        assertEquals(GameArtStage.Header("mine"), gameArtStages(7, ownHeader = "mine", ownLogo = null, grid = null).first())
        assertEquals(
            GameArtStage.Hero(hero, listOf("my logo", logo)),
            gameArtStages(7, ownHeader = null, ownLogo = "my logo", grid = null).first(),
        )
    }

    @Test
    fun aMissingCapsuleFallsBackToTheHeroWithItsLogo() {
        show(served = setOf(hero, logo))
        compose.onAllNodesWithText("Hades").assertCountEquals(0)
        assertEquals(setOf(capsule), missingWideArt.toSet())
    }

    @Test
    fun aHeroWithoutALogoShowsTheName() {
        show(served = setOf(hero))
        compose.onAllNodesWithText("Hades").assertCountEquals(1)
    }

    @Test
    fun aGameWithoutArtShowsItsName() {
        show(served = emptySet())
        compose.onAllNodesWithText("Hades").assertCountEquals(1)
        assertTrue(missingWideArt.containsAll(listOf(capsule, hero, header)))
    }

    private fun show(served: Set<SteamArt>) {
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext())
            .coroutineContext(Dispatchers.Unconfined)
            .components { add(serving(served), SteamArt::class) }
            .build()
        compose.setContent {
            Box(Modifier.size(200.dp, 112.5.dp)) {
                NextGameArt("Hades", gameArtStages(7, ownHeader = null, ownLogo = null, grid = null), loader)
            }
        }
        repeat(6) {
            compose.mainClock.advanceTimeBy(250)
            compose.waitForIdle()
        }
    }

    private fun serving(served: Set<SteamArt>) = object : Fetcher.Factory<SteamArt> {
        override fun create(data: SteamArt, options: Options, imageLoader: ImageLoader): Fetcher = Fetcher {
            if (data !in served) throw NoSuchElementException("not served")
            ImageFetchResult(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).asImage(), false, DataSource.MEMORY)
        }
    }
}
