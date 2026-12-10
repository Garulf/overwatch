package com.garulf.overwatch.home

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import coil3.request.allowHardware
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BackdropRequestTest {
    @Test
    fun backdropArtIsDecodedAsASoftwareBitmapSoItCanBeSampled() {
        val request = backdropRequest(ApplicationProvider.getApplicationContext(), "https://example.invalid/art.jpg")
        assertFalse(request.allowHardware)
    }
}
