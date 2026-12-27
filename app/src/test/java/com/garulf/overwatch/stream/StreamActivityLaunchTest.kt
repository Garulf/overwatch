package com.garulf.overwatch.stream

import android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.OverwatchApp
import com.garulf.overwatch.games.play.LaunchIntent
import com.garulf.overwatch.profile.ProfileId
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class StreamActivityLaunchTest {
    @Test
    fun withoutAPairedPcItOpensAndStays() {
        val app = ApplicationProvider.getApplicationContext<OverwatchApp>()
        val intent = app.streamIntent(LaunchIntent.OverwatchStream("7", "Portal 2", "steam:620", ProfileId("owner")))
        Robolectric.buildActivity(StreamActivity::class.java, intent).use {
            it.create()
            assertFalse(it.get().isFinishing)
            assertTrue("input skips the keyboard app", it.get().window.attributes.flags and FLAG_ALT_FOCUSABLE_IM != 0)
        }
    }
}
