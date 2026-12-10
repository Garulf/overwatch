package com.garulf.overwatch.steam

import android.graphics.Bitmap
import android.graphics.drawable.ColorDrawable
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.disk.DiskCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.garulf.overwatch.profile.ProfileId
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SteamArtFetcherTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val routes = mutableMapOf<String, Int>()
    private val requested = mutableListOf<String>()
    private lateinit var cdnBase: String
    private val library = FakeLibrary()

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                requested += path
                return if (routes[path.substringBefore('?')] == 200) {
                    MockResponse().setBody(Buffer().write(png())).setHeader("Content-Type", "image/png").setHeader("Cache-Control", "max-age=3600")
                } else {
                    MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        cdnBase = server.url("/").toString()
    }

    @After
    fun stop() {
        server.shutdown()
    }

    private fun png(): ByteArray {
        val out = ByteArrayOutputStream()
        Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    /** Robolectric cannot decode from a file-backed source, so decoding is out of scope here. */
    private object BlankDecoder : Decoder {
        override suspend fun decode() = DecodeResult(ColorDrawable(0).asImage(), isSampled = false)

        object Factory : Decoder.Factory {
            override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder =
                BlankDecoder
        }
    }

    private class FakeLibrary : SteamLibrary {
        var cached: SteamAssets? = null
        var fresh: SteamAssets? = null
        var assetsNowCalls = 0
        override val status: StateFlow<SteamStatus> = MutableStateFlow(SteamStatus.NotSetUp)
        override fun games(profile: ProfileId): Flow<List<SteamGame>?> = flowOf(null)
        override fun assets(appId: Int): Flow<SteamAssets?> = flowOf(cached)
        override suspend fun assetsNow(appId: Int): SteamAssets? {
            assetsNowCalls++
            return fresh
        }
        override suspend fun refresh(profile: ProfileId, maxAgeMs: Long) = Unit
    }

    private fun loader(withDisk: Boolean = false): ImageLoader {
        val context = RuntimeEnvironment.getApplication()
        return ImageLoader.Builder(context)
            .components {
                add(SteamArtKeyer())
                add(SteamArtFetcher.Factory({ library }, cdnBase))
                add(OkHttpNetworkFetcherFactory(callFactory = { OkHttpClient() }))
                add(BlankDecoder.Factory)
            }
            .memoryCache(null)
            .diskCache(if (withDisk) DiskCache.Builder().directory(folder.newFolder("disk").toOkioPath()).build() else null)
            .build()
    }

    private fun load(loader: ImageLoader, art: SteamArt) = runBlocking {
        loader.execute(ImageRequest.Builder(RuntimeEnvironment.getApplication()).data(art).build())
    }

    @Test
    fun fixedPathServed() {
        routes["/steam/apps/440/library_600x900.jpg"] = 200
        assertTrue(load(loader(), SteamArt(440, SteamArtKind.CAPSULE)) is SuccessResult)
        assertEquals(0, library.assetsNowCalls)
    }

    @Test
    fun hashedPathAfter404() {
        library.fresh = SteamAssets(3768760, "${cdnBase}steam/apps/3768760/abc/library_capsule.jpg?t=17", null, null, null)
        routes["/steam/apps/3768760/abc/library_capsule.jpg"] = 200
        assertTrue(load(loader(), SteamArt(3768760, SteamArtKind.CAPSULE)) is SuccessResult)
        assertEquals(1, library.assetsNowCalls)
        assertEquals(
            listOf("/steam/apps/3768760/library_600x900.jpg", "/steam/apps/3768760/abc/library_capsule.jpg?t=17"),
            requested,
        )
    }

    @Test
    fun cachedHashedPathNeedsNoLookup() {
        library.cached = SteamAssets(3768760, "${cdnBase}steam/apps/3768760/abc/library_capsule.jpg?t=17", null, null, null)
        routes["/steam/apps/3768760/abc/library_capsule.jpg"] = 200
        assertTrue(load(loader(), SteamArt(3768760, SteamArtKind.CAPSULE)) is SuccessResult)
        assertEquals(0, library.assetsNowCalls)
        assertEquals(1, requested.size)
    }

    @Test
    fun capsuleFailsWhenNothingFound() {
        assertTrue(load(loader(), SteamArt(440, SteamArtKind.CAPSULE)) is ErrorResult)
        assertEquals(1, library.assetsNowCalls)
    }

    @Test
    fun noLookupWhenCachedAssetsExisted() {
        library.cached = SteamAssets(440, null, null, null, null)
        assertTrue(load(loader(), SteamArt(440, SteamArtKind.CAPSULE)) is ErrorResult)
        assertEquals(0, library.assetsNowCalls)
    }

    @Test
    fun heroUsesHeaderAfter404s() {
        routes["/steam/apps/620/header.jpg"] = 200
        assertTrue(load(loader(), SteamArt(620, SteamArtKind.HERO)) is SuccessResult)
        assertEquals(
            listOf("/steam/apps/620/library_hero.jpg", "/steam/apps/620/header.jpg"),
            requested,
        )
    }

    @Test
    fun secondLoadServedFromDiskCache() {
        routes["/steam/apps/440/library_600x900.jpg"] = 200
        val loader = loader(withDisk = true)
        assertTrue(load(loader, SteamArt(440, SteamArtKind.CAPSULE)) is SuccessResult)
        assertTrue(load(loader, SteamArt(440, SteamArtKind.CAPSULE)) is SuccessResult)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun nothingSecretIsSentToTheCdn() {
        routes["/steam/apps/440/header.jpg"] = 200
        load(loader(), SteamArt(440, SteamArtKind.HEADER))
        val request = server.takeRequest()
        assertEquals(null, request.getHeader("X-Plex-Token"))
        assertTrue(!request.path.orEmpty().contains("key="))
    }
}
