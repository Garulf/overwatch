package com.garulf.overwatch.apps.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.CachePolicy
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

    private val app = LaunchableApp("pkg.alpha", "alpha.Main", "Alpha", isLeanback = true)
    private val cached = "https://cdn2.steamgriddb.com/cached.png"
    private val installedRequests = CopyOnWriteArrayList<AppArtKey>()
    private val imageRequests = CopyOnWriteArrayList<BannerRequest>()

    private data class BannerRequest(val url: String, val cacheOnly: Boolean)

    private fun <T : Any> recording(available: (T, Options) -> Boolean) = object : Fetcher.Factory<T> {
        override fun create(data: T, options: Options, imageLoader: ImageLoader) = Fetcher {
            if (!available(data, options)) throw NoSuchElementException()
            ImageFetchResult(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).asImage(), false, DataSource.MEMORY)
        }
    }

    private fun loader(
        installed: Boolean = true,
        cachedUrl: String? = null,
    ) = ImageLoader.Builder(ApplicationProvider.getApplicationContext())
        .coroutineContext(Dispatchers.Unconfined)
        .components {
            add(recording<AppArtKey> { key, _ ->
                installedRequests.add(key)
                installed || key.kind != ArtKind.BANNER
            }, AppArtKey::class)
            add(recording<Uri> { uri, options ->
                val request = BannerRequest(uri.toString(), options.networkCachePolicy == CachePolicy.DISABLED)
                imageRequests.add(request)
                !request.cacheOnly || request.url == cachedUrl
            }, Uri::class)
        }
        .build()

    private fun awaitArtwork(description: String, condition: () -> Boolean) {
        compose.waitUntil(description, 5_000) {
            // Coil's AsyncImage needs an Android layout pass to resolve its size under Robolectric.
            compose.waitForIdle()
            condition()
        }
    }

    private fun labelHidden() = compose.onAllNodesWithText(app.label).fetchSemanticsNodes().isEmpty()

    @Test
    fun disablingAutomaticArtRestoresTheLabelWhenAndroidHasNoBanner() {
        val loader = loader(installed = false)
        val automatic = "https://cdn2.steamgriddb.com/automatic.png"
        val source = mutableStateOf<AppBanners?>(AppBanners({ null }) { automatic })
        compose.setContent {
            CompositionLocalProvider(LocalAppBanners provides source.value) {
                OverwatchTheme { AppTile(app, loader, onClick = {}) }
            }
        }
        awaitArtwork("automatic banner replaces the label") {
            BannerRequest(automatic, cacheOnly = false) in imageRequests && labelHidden()
        }
        compose.onNodeWithContentDescription(app.label).assertExists()
        compose.runOnIdle { source.value = null }
        awaitArtwork("icon and label return after disabling automatic art") {
            app.artKey(ArtKind.ICON) in installedRequests && !labelHidden()
        }
        compose.onNodeWithText(app.label).assertExists()
        compose.onNodeWithContentDescription(app.label).assertDoesNotExist()
    }

    @Test
    fun cachedBytesHideTheLabelWhileRefreshIsPendingWithoutAnInstalledBanner() {
        val loader = loader(installed = false, cachedUrl = cached)
        val pending = CompletableDeferred<String?>()
        val banners = AppBanners({ cached }) { pending.await() }
        compose.setContent {
            CompositionLocalProvider(LocalAppBanners provides banners) {
                OverwatchTheme { AppTile(app, loader, onClick = {}) }
            }
        }
        awaitArtwork("cached banner replaces the label before refresh") {
            imageRequests.isNotEmpty() && labelHidden()
        }
        compose.runOnIdle { pending.complete(null) }
        compose.onNodeWithText(app.label).assertDoesNotExist()
        compose.onNodeWithContentDescription(app.label).assertExists()
        assertEquals(listOf(BannerRequest(cached, cacheOnly = true)), imageRequests)
    }

    @Test
    fun installedBannerDisplaysDuringLookupAndManualChoiceCancelsRefresh() {
        val loader = loader()
        val pending = CompletableDeferred<String>()
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val banners = AppBanners({ cached }) {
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
        awaitArtwork("installed banner displays after a cache miss") {
            started.isCompleted && labelHidden()
        }
        assertEquals(listOf(app.artKey(ArtKind.BANNER)), installedRequests)
        val cacheMiss = BannerRequest(cached, cacheOnly = true)
        assertEquals(listOf(cacheMiss), imageRequests)
        val chosen = BannerRequest(manual, cacheOnly = false)
        compose.runOnIdle { custom.value = true }
        awaitArtwork("manual art cancels the refresh") { cancelled.isCompleted && chosen in imageRequests }
        compose.runOnIdle { pending.complete("https://cdn2.steamgriddb.com/automatic.png") }
        compose.onNodeWithContentDescription(app.label).assertExists()
        compose.onNodeWithText(app.label).assertDoesNotExist()
        assertEquals(listOf(cacheMiss, chosen), imageRequests)
    }

    @Test
    fun labelShowsOnTheFirstFrameBeforeAnyBannerLoads() {
        compose.mainClock.autoAdvance = false
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent { OverwatchTheme { AppTile(app, loader, onClick = {}) } }
        compose.onNodeWithText(app.label).assertExists()
    }

    @Test
    fun labelStaysWhenTheBannerCannotLoad() {
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent { OverwatchTheme { AppTile(app, loader, onClick = {}) } }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText(app.label).assertExists()
    }
}
