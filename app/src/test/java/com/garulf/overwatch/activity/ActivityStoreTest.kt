package com.garulf.overwatch.activity

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.garulf.overwatch.profile.ProfileId
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ActivityStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val a = ProfileId("a")
    private val b = ProfileId("b")
    private var viewer: ProfileId? = a
    private val zone = ZoneId.of("America/New_York")
    private val midnight = Instant.parse("2026-03-09T04:00:00Z")
    private val day = midnight.atZone(zone).toLocalDate().toEpochDay()
    private var now = midnight.toEpochMilli() - 60_000
    private val data by lazy {
        PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "activity.preferences_pb") }
    }
    private val store by lazy { ActivityStore(data, { viewer }, { now }, { zone }) }

    @After
    fun close() = scope.cancel()

    @Test
    fun requiresConsentAndTheRightViewerAndForgetsOnlyOneProfile() = runBlocking {
        store.recordLaunch(a, "app", now)
        store.recordPlayback(a, now, 500)
        store.setEnabled(b, true)
        assertNull(store.observe(a).first())
        assertNull(store.observe(b).first())
        store.setEnabled(a, true)
        store.recordLaunch(a, "app", now)
        viewer = null
        store.recordLaunch(a, "app", now)
        viewer = b
        store.recordLaunch(a, "app", now)
        store.setEnabled(b, true)
        store.recordLaunch(b, "other", now)
        assertEquals(mapOf("app" to 1), store.observe(a).first()!!.days.values.single().launches)
        store.forget(a)
        store.recordLaunch(a, "late", now)
        assertNull(store.observe(a).first())
        assertEquals(mapOf("other" to 1), store.observe(b).first()!!.days.values.single().launches)
    }

    @Test
    fun splitsMonotonicPlaybackAtLocalMidnightAfterDaylightSavingChange() = runBlocking {
        store.setEnabled(a, true)
        now = midnight.toEpochMilli() + 1_250
        store.recordLaunch(a, "app", now)
        store.recordPlayback(a, now, 4_000)
        store.recordLaunch(a, "app", now)
        store.recordPlayback(a, now, -1)
        store.recordPlayback(a, now, MAX_INTERVAL_MS + 1)
        val days = store.observe(a).first()!!.days
        assertEquals(DailyTotals(2_750), days[day - 1])
        assertEquals(DailyTotals(1_250, mapOf("app" to 2)), days[day])
    }

    @Test
    fun discardsOldBucketsAndPendingWritesAfterClearing() = runBlocking {
        store.setEnabled(a, true)
        store.recordLaunch(a, "old", now)
        now += 30L * 86_400_000
        assertEquals(emptyMap<Long, DailyTotals>(), store.observe(a).first()!!.days)
        store.recordLaunch(a, "new", now)
        assertEquals(mapOf("new" to 1), store.observe(a).first()!!.days.values.single().launches)
        store.setEnabled(a, false)
        assertNull(store.observe(a).first())
        now += 500
        store.setEnabled(a, true)
        store.recordLaunch(a, "late", now - 1)
        store.recordPlayback(a, now, 1_000)
        assertEquals(LocalActivity(now), store.observe(a).first())
    }
}
