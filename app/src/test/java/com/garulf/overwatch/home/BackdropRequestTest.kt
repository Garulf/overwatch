package com.garulf.overwatch.home

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import coil3.request.CachePolicy
import coil3.size.Precision
import coil3.request.allowHardware
import coil3.size.Size
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BackdropRequestTest {
    private val request = backdropRequest(ApplicationProvider.getApplicationContext(), "https://example.invalid/art.jpg")

    @Test
    fun backdropArtIsDecodedAsASoftwareBitmapSoItCanBeSampled() {
        assertFalse(request.allowHardware)
    }

    @Test
    fun backdropArtIsDecodedNoLargerThanTwiceTheSample() {
        assertEquals(Size(320, 180), runBlocking { request.sizeResolver.size() })
        assertEquals(Precision.INEXACT, request.precision)
    }

    @Test
    fun backdropArtStaysOutOfTheSharedMemoryCache() {
        assertEquals(CachePolicy.DISABLED, request.memoryCachePolicy)
    }
}
