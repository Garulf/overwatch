package com.garulf.overwatch.youtube

import android.app.Application
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.Options
import coil3.size.Size
import com.garulf.overwatch.apps.ArtSize
import com.garulf.overwatch.ui.art.DecodeSizeInterceptor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class YouTubeThumbTest {
    private val base = "https://i.ytimg.com/vi/v0000000001"

    @Test
    fun cardCandidates() {
        assertEquals(
            listOf("$base/hqdefault.jpg", "$base/mqdefault.jpg"),
            thumbCandidates(YouTubeThumb("v0000000001", ThumbKind.CARD)),
        )
    }

    @Test
    fun wideCandidates() {
        assertEquals(
            listOf("$base/maxresdefault.jpg", "$base/hqdefault.jpg"),
            thumbCandidates(YouTubeThumb("v0000000001", ThumbKind.WIDE)),
        )
    }

    @Test
    fun decodeSizesPinned() {
        assertEquals(ArtSize(400, 300), ThumbKind.CARD.decode)
        assertEquals(ArtSize(774, 436), ThumbKind.WIDE.decode)
        ThumbKind.entries.forEach { kind ->
            val chain = RecordingChain(YouTubeThumb("v0000000001", kind))
            runBlocking { DecodeSizeInterceptor().intercept(chain) }
            assertEquals(Size(kind.decode.width, kind.decode.height), chain.sizeAtProceed)
        }
    }

    @Test
    fun keyerNamesVideoAndKind() {
        val keyer = YouTubeThumbKeyer()
        val options = Options(RuntimeEnvironment.getApplication())
        assertEquals("yt-thumb:v0000000001:CARD", keyer.key(YouTubeThumb("v0000000001", ThumbKind.CARD), options))
        assertEquals("yt-thumb:v0000000001:WIDE", keyer.key(YouTubeThumb("v0000000001", ThumbKind.WIDE), options))
    }

    private class RecordingChain(
        data: Any,
        override val size: Size = Size(100, 50),
        private val seen: MutableList<Size> = mutableListOf(),
    ) : Interceptor.Chain {
        override val request: ImageRequest =
            ImageRequest.Builder(RuntimeEnvironment.getApplication()).data(data).build()
        val sizeAtProceed: Size get() = seen.single()

        override fun withRequest(request: ImageRequest): Interceptor.Chain = this

        override fun withSize(size: Size): Interceptor.Chain = RecordingChain(request.data, size, seen)

        override suspend fun proceed(): ImageResult {
            seen += size
            return ErrorResult(null, request, IllegalStateException("recorded"))
        }
    }
}
