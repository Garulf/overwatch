package com.garulf.overwatch.youtube

import android.app.Application
import android.graphics.Bitmap
import android.graphics.drawable.ColorDrawable
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.disk.DiskCache
import coil3.fetch.SourceFetchResult
import coil3.network.HttpException
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import java.io.ByteArrayOutputStream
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
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class YouTubeThumbFetcherTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val routes = mutableMapOf<String, Int>()
    private val requested = mutableListOf<String>()
    private lateinit var base: String

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                requested += path
                return when (routes[path]) {
                    200 -> MockResponse().setBody(Buffer().write(png())).setHeader("Content-Type", "image/png")
                        .setHeader("Cache-Control", "max-age=3600")
                    500 -> MockResponse().setResponseCode(500)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        base = server.url("/").toString()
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

    private object BlankDecoder : Decoder {
        override suspend fun decode() = DecodeResult(ColorDrawable(0).asImage(), isSampled = false)

        object Factory : Decoder.Factory {
            override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder =
                BlankDecoder
        }
    }

    private fun loader(withDisk: Boolean = false): ImageLoader =
        ImageLoader.Builder(RuntimeEnvironment.getApplication())
            .components {
                add(YouTubeThumbKeyer())
                add(YouTubeThumbFetcher.Factory(base))
                add(OkHttpNetworkFetcherFactory(callFactory = { OkHttpClient() }))
                add(BlankDecoder.Factory)
            }
            .memoryCache(null)
            .diskCache(if (withDisk) DiskCache.Builder().directory(folder.newFolder("disk").toOkioPath()).build() else null)
            .build()

    private fun load(loader: ImageLoader, thumb: YouTubeThumb) = runBlocking {
        loader.execute(ImageRequest.Builder(RuntimeEnvironment.getApplication()).data(thumb).build())
    }

    private val wide = YouTubeThumb("v0000000001", ThumbKind.WIDE)

    @Test
    fun maxresServedWhenPresent() {
        routes["/vi/v0000000001/maxresdefault.jpg"] = 200
        assertTrue(load(loader(), wide) is SuccessResult)
        assertEquals(listOf("/vi/v0000000001/maxresdefault.jpg"), requested)
    }

    @Test
    fun wideFallsBackAfter404() {
        routes["/vi/v0000000001/hqdefault.jpg"] = 200
        assertTrue(load(loader(), wide) is SuccessResult)
        assertEquals(listOf("/vi/v0000000001/maxresdefault.jpg", "/vi/v0000000001/hqdefault.jpg"), requested)
    }

    @Test
    fun allMissingFails() {
        val result = load(loader(), wide)
        assertTrue(result is ErrorResult)
        val error = (result as ErrorResult).throwable
        assertTrue(error is HttpException)
        assertEquals(404, (error as HttpException).response.code)
        assertEquals(2, requested.size)
    }

    @Test
    fun serverErrorIsNotSkipped() {
        routes["/vi/v0000000001/maxresdefault.jpg"] = 500
        routes["/vi/v0000000001/hqdefault.jpg"] = 200
        assertTrue(load(loader(), wide) is ErrorResult)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun secondLoadServedFromDiskCache() {
        routes["/vi/v0000000001/maxresdefault.jpg"] = 200
        val loader = loader(withDisk = true)
        assertTrue(load(loader, wide) is SuccessResult)
        assertTrue(load(loader, wide) is SuccessResult)
        assertEquals(1, server.requestCount)
    }
}
