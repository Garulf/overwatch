package com.garulf.overwatch.apps

import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AppGridBannerTest {
    @Test
    fun cachedImageIsShownBeforeRefreshCompletes() = runTest {
        val pending = CompletableDeferred<String>()
        val refreshing = CompletableDeferred<Unit>()
        val requests = mutableListOf<Pair<String, Boolean>>()
        val banners = AppBanners({ "cached" }) { title ->
            assertEquals("Netflix", title)
            refreshing.complete(Unit)
            pending.await()
        }
        val loading = launch {
            banners.load("Netflix") { url, cacheOnly ->
                requests += url to cacheOnly
                true
            }
        }
        refreshing.await()
        assertEquals(listOf("cached" to true), requests)
        pending.complete("new")
        loading.join()
        assertEquals(listOf("cached" to true, "new" to false), requests)
    }

    @Test
    fun matchingUrlOnlyDownloadsWhenTheBytesAreMissing() = runTest {
        val banners = AppBanners({ "same" }) { "same" }
        for (hit in listOf(true, false)) {
            val requests = mutableListOf<Boolean>()
            banners.load("Netflix") { _, cacheOnly ->
                requests += cacheOnly
                hit
            }
            assertEquals(if (hit) listOf(true) else listOf(true, false), requests)
        }
    }

    @Test
    fun failedLookupAndFailedDownloadLeaveCachedArtInPlace() = runTest {
        for (refresh in listOf<suspend (String) -> String?>({ null }, { throw IOException("offline") }, { "broken" })) {
            var visible = "installed"
            AppBanners({ "cached" }, refresh).load("Netflix") { url, _ ->
                if (url == "broken") return@load false
                visible = url
                true
            }
            assertEquals("cached", visible)
        }
    }

    @Test
    fun cancelledLookupDoesNotStartAnotherRequest() {
        assertThrows(CancellationException::class.java) {
            runTest {
                AppBanners({ throw CancellationException() }) { error("refresh") }
                    .load("Netflix") { _, _ -> error("download") }
            }
        }
    }
}
