package com.garulf.overwatch.apps

import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Bitmap
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class AppGridBannerTest {
    private val server = MockWebServer()
    private val lookups = mutableListOf<String>()
    private var grid: suspend (String) -> String? = { null }

    @After
    fun tearDown() = server.shutdown()

    private val app = LaunchableApp("not.installed.netflix", "Main", "Netflix", isLeanback = true)

    private fun png(): Buffer {
        val out = ByteArrayOutputStream()
        Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out)
        return Buffer().write(out.toByteArray())
    }

    private fun load(kind: ArtKind): ImageResult {
        val context = RuntimeEnvironment.getApplication()
        val loader = ImageLoader.Builder(context)
            .components {
                add(AppArtKeyer())
                add(AppArtFetcher.Factory(context) { title -> lookups += title; grid(title) })
                add(OkHttpNetworkFetcherFactory(callFactory = { OkHttpClient() }))
            }
            .memoryCache(null)
            .diskCache(null)
            .build()
        return runBlocking { loader.execute(ImageRequest.Builder(context).data(app.artKey(kind)).build()) }
    }

    private fun fellBackToTheSystemBanner(result: ImageResult) =
        result is ErrorResult && result.throwable is PackageManager.NameNotFoundException

    @Test
    fun bannerUsesSteamGridDbArtFoundByTheAppLabel() {
        server.enqueue(MockResponse().setHeader("Content-Type", "image/png").setBody(png()))
        grid = { server.url("/grid.png").toString() }
        val result = load(ArtKind.BANNER)
        assertTrue(result is SuccessResult)
        assertEquals(DataSource.NETWORK, (result as SuccessResult).dataSource)
        assertEquals(listOf("Netflix"), lookups)
    }

    @Test
    fun noMatchFallsBackToTheAppsOwnBanner() {
        grid = { null }
        assertTrue(fellBackToTheSystemBanner(load(ArtKind.BANNER)))
    }

    @Test
    fun aLookupErrorFallsBackToTheAppsOwnBanner() {
        grid = { throw IOException("offline") }
        assertTrue(fellBackToTheSystemBanner(load(ArtKind.BANNER)))
    }

    @Test
    fun aMissingImageFallsBackToTheAppsOwnBanner() {
        server.enqueue(MockResponse().setResponseCode(404))
        grid = { server.url("/gone.png").toString() }
        assertTrue(fellBackToTheSystemBanner(load(ArtKind.BANNER)))
    }

    @Test
    fun iconsNeverAskSteamGridDb() {
        grid = { error("icons must not look up grids") }
        load(ArtKind.ICON)
        assertEquals(emptyList<String>(), lookups)
    }
}
