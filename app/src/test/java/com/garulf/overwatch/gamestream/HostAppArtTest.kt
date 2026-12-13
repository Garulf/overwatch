package com.garulf.overwatch.gamestream

import android.app.Application
import org.robolectric.annotation.Config
import android.graphics.Bitmap
import coil3.ImageLoader
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class HostAppArtTest {
    private val art = HostAppArt("11111111-2222-3333-4444-555555555555", "7")
    private var cached: ByteArray? = null
    private var lookups = mutableListOf<String>()

    private fun png(): ByteArray {
        val out = ByteArrayOutputStream()
        Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    private fun load(): coil3.request.ImageResult {
        val loader = ImageLoader.Builder(RuntimeEnvironment.getApplication())
            .components {
                add(HostAppArtKeyer())
                add(HostAppArtFetcher.Factory { hostId, appId -> lookups += "$hostId:$appId"; cached })
            }
            .memoryCache(null)
            .diskCache(null)
            .build()
        return runBlocking { loader.execute(ImageRequest.Builder(RuntimeEnvironment.getApplication()).data(art).build()) }
    }

    @Test
    fun bytesFromCachedFile() {
        cached = png()
        assertTrue(load() is SuccessResult)
        assertEquals(listOf("11111111-2222-3333-4444-555555555555:7"), lookups)
    }

    @Test
    fun failsWhenNoCachedArt() {
        cached = null
        assertTrue(load() is ErrorResult)
    }

    @Test
    fun keyNamesHostAndApp() {
        val key = HostAppArtKeyer().key(art, coil3.request.Options(RuntimeEnvironment.getApplication()))
        assertEquals("host-art:11111111-2222-3333-4444-555555555555:7", key)
    }

    @Test
    fun differentHostsGetDifferentKeysAndBytes() {
        val options = coil3.request.Options(RuntimeEnvironment.getApplication())
        val other = HostAppArt("66666666-2222-3333-4444-555555555555", "7")
        assertTrue(HostAppArtKeyer().key(art, options) != HostAppArtKeyer().key(other, options))
        val loader = ImageLoader.Builder(RuntimeEnvironment.getApplication())
            .components {
                add(HostAppArtKeyer())
                add(HostAppArtFetcher.Factory { hostId, _ -> if (hostId == art.hostId) png() else null })
            }
            .memoryCache(null)
            .diskCache(null)
            .build()
        fun run(data: HostAppArt) = runBlocking { loader.execute(ImageRequest.Builder(RuntimeEnvironment.getApplication()).data(data).build()) }
        assertTrue(run(art) is SuccessResult)
        assertTrue(run(other) is ErrorResult)
    }

    private class SilentlyCountingApi : GameStreamApi {
        var calls = 0
        private fun hit(): Nothing {
            calls++
            throw java.io.IOException("the host must not be contacted")
        }
        override suspend fun serverInfo(host: GameHostConfig, pairing: Pairing?): ServerInfo = hit()
        override suspend fun appList(host: GameHostConfig, pairing: Pairing): List<HostApp> = hit()
        override suspend fun appAsset(host: GameHostConfig, pairing: Pairing, appId: String): ByteArray = hit()
        override suspend fun pair(
            host: GameHostConfig,
            params: List<Pair<String, String>>,
            httpsWith: Pairing?,
            waitForPin: Boolean,
        ): PairResponse = hit()
        override suspend fun cancel(host: GameHostConfig, pairing: Pairing): Boolean = hit()
    }

    @Test
    fun neverCallsHostApi() {
        val tmp = kotlin.io.path.createTempDirectory("hostartfetch").toFile()
        try {
            java.io.File(tmp, "${art.hostId}").mkdirs()
            java.io.File(tmp, "${art.hostId}/${art.appId}.png").writeBytes(png())
            val api = SilentlyCountingApi()
            val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob())
            val host = GameHostRepository(
                config = kotlinx.coroutines.flow.flowOf(GameHostConfig(address = "192.168.1.20")),
                pairing = kotlinx.coroutines.flow.flowOf(Pairing(art.hostId, "pem")),
                api = api,
                dao = InMemoryHostAppDao(),
                artDir = tmp,
                wol = WakeOnLan(object : DatagramSender {
                    override fun send(bytes: ByteArray, target: java.net.InetSocketAddress) = Unit
                }),
                updateHost = {},
                clock = { 0L },
                scope = scope,
                io = kotlinx.coroutines.Dispatchers.IO,
            )
            val loader = ImageLoader.Builder(RuntimeEnvironment.getApplication())
                .components { add(HostAppArtFetcher.Factory(host::appArt)) }
                .memoryCache(null)
                .diskCache(null)
                .build()
            val result = runBlocking {
                loader.execute(ImageRequest.Builder(RuntimeEnvironment.getApplication()).data(art).build())
            }
            assertTrue(result is SuccessResult)
            assertEquals(0, api.calls)
            scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        } finally {
            tmp.deleteRecursively()
        }
    }
}
