package com.garulf.overwatch.stream

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StreamSurfaceTest {
    @Test
    fun theFocusedVideoIsNotTinted() {
        val surface = streamSurfaceView(ApplicationProvider.getApplicationContext<Context>())
        assertTrue(surface.isFocusable)
        assertFalse(surface.defaultFocusHighlightEnabled)
    }
}
