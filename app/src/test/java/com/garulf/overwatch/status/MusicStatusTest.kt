package com.garulf.overwatch.status

import android.app.Application
import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MusicStatusTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val updates = mutableListOf<Pair<MusicStatus, Long>>()
    private val receiver = MusicStatusReceiver { status, ttl -> updates.add(status to ttl) }

    private fun signal(screen: String, at: Long = SystemClock.elapsedRealtime()) =
        Intent("com.garulf.musicassistanttv.action.STATUS").putExtra("sent_at", at).putExtra("screen", screen)

    @Test fun showsTheTrackAndClearsItWhenPlaybackStops() {
        receiver.onReceive(app, signal("browse").putExtra("title", "Signal").putExtra("artist", "Echo"))
        receiver.onReceive(app, signal("player").putExtra("local_playing", true).putExtra("title", "Signal"))
        receiver.onReceive(app, signal("background"))
        assertEquals(
            listOf(MusicStatus(track = "Signal  ·  Echo"), MusicStatus(true, true, "Signal"), MusicStatus()),
            updates.map { it.first },
        )
    }

    @Test fun rejectsStaleOrOutOfOrderSignalsAndOnlyExtendsForTheRemainingLifetime() {
        shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.SECONDS)
        val now = SystemClock.elapsedRealtime()
        receiver.onReceive(app, signal("player", now - 15_000))
        receiver.onReceive(app, signal("player", now + 1))
        receiver.onReceive(app, signal("unknown", now))
        receiver.onReceive(app, signal("browse", now - 2_000))
        receiver.onReceive(app, signal("player", now - 3_000))
        assertEquals(listOf(MusicStatus() to 13_000L), updates)
    }
}
