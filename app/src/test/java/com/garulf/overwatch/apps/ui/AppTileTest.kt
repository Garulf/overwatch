package com.garulf.overwatch.apps.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.Options
import com.garulf.overwatch.apps.AppArtKey
import com.garulf.overwatch.apps.AppBanners
import com.garulf.overwatch.apps.ArtKind
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.ui.LocalArtwork
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.theme.OverwatchTheme
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class AppTileTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val requests = CopyOnWriteArrayList<Any>()

    private fun <T : Any> recording(installed: Boolean = true) = object : Fetcher.Factory<T> {
        override fun create(data: T, options: Options, imageLoader: ImageLoader) = Fetcher {
            requests.add(data)
            if (!installed && data is AppArtKey && data.kind == ArtKind.BANNER) throw NoSuchElementException()
            ImageFetchResult(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).asImage(), false, DataSource.MEMORY)
        }
    }

    private fun loader(installed: Boolean = true) = ImageLoader.Builder(ApplicationProvider.getApplicationContext())
        .coroutineContext(Dispatchers.Unconfined)
        .components {
            add(recording<AppArtKey>(installed), AppArtKey::class)
            add(recording<Uri>(), Uri::class)
        }
        .build()

    @Test
    fun disablingAutomaticArtRestoresTheLabelWhenAndroidHasNoBanner() {
        val loader = loader(installed = false)
        val app = LaunchableApp("pkg.alpha", "alpha.Main", "Alpha", isLeanback = true)
        val automatic = "https://cdn2.steamgriddb.com/automatic.png"
        val source = mutableStateOf<AppBanners?>(AppBanners({ null }) { automatic })
        compose.setContent {
            CompositionLocalProvider(LocalAppBanners provides source.value) {
                OverwatchTheme { AppTile(app, loader, onClick = {}) }
            }
        }
        compose.waitUntil(5_000) {
            requests.any { it.toString() == automatic } && compose.onAllNodesWithText(app.label).fetchSemanticsNodes().isEmpty()
        }
        source.value = null
        compose.waitUntil(5_000) { requests.contains(app.artKey(ArtKind.ICON)) }
        compose.onNodeWithText(app.label).assertExists()
    }

    @Test
    fun installedBannerDisplaysDuringLookupAndManualChoiceCancelsRefresh() {
        val loader = loader()
        val app = LaunchableApp("pkg.alpha", "alpha.Main", "Alpha", isLeanback = true)
        val pending = CompletableDeferred<String>()
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val banners = AppBanners({ null }) {
            started.complete(Unit)
            try {
                pending.await()
            } finally {
                cancelled.complete(Unit)
            }
        }
        val manual = "https://cdn2.steamgriddb.com/manual.png"
        val custom = mutableStateOf(false)
        compose.setContent {
            val choices = if (custom.value) mapOf(app.itemKey to mapOf(GridKind.HEADER to manual)) else emptyMap()
            CompositionLocalProvider(LocalAppBanners provides banners, LocalArtwork provides choices, LocalLowEffects provides true) {
                OverwatchTheme { AppTile(app, loader, onClick = {}) }
            }
        }
        compose.waitUntil(5_000) {
            started.isCompleted && compose.onAllNodesWithText(app.label).fetchSemanticsNodes().isEmpty()
        }
        assertEquals(listOf(app.artKey(ArtKind.BANNER)), requests)
        custom.value = true
        compose.waitUntil(5_000) { cancelled.isCompleted && requests.last().toString() == manual }
        pending.complete("https://cdn2.steamgriddb.com/automatic.png")
        compose.waitForIdle()
        assertEquals(manual, requests.filterIsInstance<Uri>().single().toString())
    }

    @Test
    fun labelShowsOnTheFirstFrameBeforeAnyBannerLoads() {
        compose.mainClock.autoAdvance = false
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        val app = LaunchableApp("pkg.alpha", "alpha.Main", "Alpha", isLeanback = true)
        compose.setContent { OverwatchTheme { AppTile(app, loader, onClick = {}) } }
        compose.onNodeWithText("Alpha").assertExists()
    }

    @Test
    fun labelStaysWhenTheBannerCannotLoad() {
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        val app = LaunchableApp("pkg.alpha", "alpha.Main", "Alpha", isLeanback = true)
        compose.setContent { OverwatchTheme { AppTile(app, loader, onClick = {}) } }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Alpha").assertExists()
    }
}
