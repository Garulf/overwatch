package com.garulf.overwatch.notify

import com.garulf.overwatch.data.FakeOwnEventDao
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationCenterTest {
    private var now = 1_000_000L
    private val dao = FakeOwnEventDao()

    private fun TestScope.center(): NotificationCenter =
        NotificationCenter(dao, this, clock = { now }).also { advanceUntilIdle() }

    private fun installed(pkg: String, title: String = "App installed") =
        OwnEvent(NoticeFamily.APPS, pkg, title, "Label $pkg", NoticeTarget.OpenApp(pkg))

    private fun system(key: String, postedAt: Long = now) = Notice(
        key = key, family = NoticeFamily.SYSTEM, title = "Made-up title $key", body = "Made-up body",
        packageName = "com.example.chat", postedAt = postedAt, firstSeenAt = null, target = NoticeTarget.SystemIntent(key),
    )

    private fun TestScope.postAndSettle(center: NotificationCenter, event: OwnEvent) {
        center.post(event)
        advanceUntilIdle()
        now += 1_000
    }

    @Test
    fun postedOwnEventIsUnseenAndListedFirst() = runTest {
        val center = center()
        postAndSettle(center, installed("com.a"))
        postAndSettle(center, installed("com.b"))

        assertEquals(listOf("apps:com.b", "apps:com.a"), center.notices.value.map { it.key })
        assertNull(center.notices.value.first().firstSeenAt)
        assertEquals(2, center.unseenCount.value)
    }

    @Test
    fun repostSameKeyReplacesRowAndCountsUnseenAgain() = runTest {
        val center = center()
        postAndSettle(center, installed("com.a"))
        postAndSettle(center, installed("com.b"))
        center.markAllSeen()
        assertEquals(0, center.unseenCount.value)

        postAndSettle(center, installed("com.a", title = "App updated"))

        assertEquals(listOf("apps:com.a", "apps:com.b"), center.notices.value.map { it.key })
        assertEquals("App updated", center.notices.value.first().title)
        assertNull(center.notices.value.first().firstSeenAt)
        assertEquals(1, center.unseenCount.value)
    }

    @Test
    fun markAllSeenZeroesCountAndSetsFirstSeenAt() = runTest {
        val center = center()
        postAndSettle(center, installed("com.a"))
        center.onSystemPosted(system("sys:1"))
        advanceUntilIdle()
        assertEquals(2, center.unseenCount.value)

        center.markAllSeen()

        assertEquals(0, center.unseenCount.value)
        assertTrue(center.notices.value.all { it.firstSeenAt == now })
    }

    @Test
    fun isNewForTenMinutesAfterFirstSeen() = runTest {
        val center = center()
        postAndSettle(center, installed("com.a"))
        val seenAt = now
        center.markAllSeen()
        val notice = center.notices.value.single()

        assertTrue(center.isNew(notice, seenAt + 599_999))
        assertFalse(center.isNew(notice, seenAt + 600_000))
    }

    @Test
    fun ownEventExpires48HoursAfterFirstSeen() = runTest {
        val center = center()
        postAndSettle(center, installed("com.a"))
        val seenAt = now
        center.markAllSeen()

        now = seenAt + 172_799_999
        center.markAllSeen()
        assertEquals(1, center.notices.value.size)

        now = seenAt + 172_800_000
        center.markAllSeen()
        assertTrue(center.notices.value.isEmpty())
    }

    @Test
    fun ownEventsCappedAtFifty() = runTest {
        val center = center()
        repeat(55) { postAndSettle(center, installed("com.app$it")) }

        val keys = center.notices.value.map { it.key }
        assertEquals(50, keys.size)
        assertEquals("apps:com.app54", keys.first())
        assertEquals("apps:com.app5", keys.last())
        assertEquals(50, NotificationCenter(dao, this, { now }).also { advanceUntilIdle() }.notices.value.size)
    }

    @Test
    fun fiftyRepostsOfOneKeyEmitOneRowAndFiftyArrivals() = runTest {
        val center = center()
        val arrivals = mutableListOf<Notice>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { center.arrivals.collect { arrivals += it } }

        repeat(50) { postAndSettle(center, installed("com.a", title = "App updated $it")) }

        assertEquals(1, center.notices.value.size)
        assertEquals("App updated 49", center.notices.value.single().title)
        assertEquals(50, arrivals.size)
        assertTrue(arrivals.all { it.key == "apps:com.a" })
    }

    @Test
    fun restartRequiredNoticeDoesNotToast() = runTest {
        val center = center()
        val arrivals = mutableListOf<Notice>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { center.arrivals.collect { arrivals += it } }

        postAndSettle(center, restartRequiredEvent())
        postAndSettle(center, updateAvailableEvent("0.24.0"))

        assertEquals(listOf("Update Available"), arrivals.map { it.title })
        assertEquals(NoticeTarget.SoftwareUpdates, center.notices.value.single().target)
        assertEquals(NoticeFamily.UPDATES, center.notices.value.single().family)
    }

    @Test
    fun updatedNoticeIsListedWithoutToastingOnArrival() = runTest {
        val center = center()
        val arrivals = mutableListOf<Notice>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { center.arrivals.collect { arrivals += it } }

        postAndSettle(center, updatedEvent("0.24.0"))

        assertTrue(arrivals.isEmpty())
        assertEquals("Overwatch updated", center.notices.value.single().title)
    }

    @Test
    fun toastOfAnEventStoresNothingAndFollowsItsFamily() = runTest {
        val center = center()

        assertEquals("Now on 0.24.0", center.toastOf(updatedEvent("0.24.0"))?.body)
        advanceUntilIdle()
        assertTrue(center.notices.value.isEmpty())

        center.setEnabledFamilies(NoticeFamily.entries.toSet() - NoticeFamily.UPDATES)
        assertNull(center.toastOf(updatedEvent("0.24.0")))
    }

    @Test
    fun disabledFamilyHiddenFromNoticesAndCount() = runTest {
        val center = center()
        postAndSettle(center, installed("com.a"))
        center.onSystemPosted(system("sys:1"))
        advanceUntilIdle()

        center.setEnabledFamilies(setOf(NoticeFamily.SYSTEM, NoticeFamily.GAME_HOST, NoticeFamily.BACKUP))

        assertEquals(listOf("sys:1"), center.notices.value.map { it.key })
        assertEquals(1, center.unseenCount.value)
    }

    @Test
    fun systemRemovedDropsRowAndCount() = runTest {
        val center = center()
        center.replaceSystem(listOf(system("sys:1"), system("sys:2")))
        assertEquals(2, center.unseenCount.value)

        center.onSystemRemoved("sys:1")

        assertEquals(listOf("sys:2"), center.notices.value.map { it.key })
        assertEquals(1, center.unseenCount.value)
    }

    @Test
    fun ownEventsAndSeenStateSurviveANewCenter() = runTest {
        val first = center()
        postAndSettle(first, installed("com.a"))
        postAndSettle(first, installed("com.b"))
        first.markAllSeen()
        val seenAt = now
        postAndSettle(first, installed("com.c"))
        first.onSystemPosted(system("sys:1"))

        val second = NotificationCenter(dao, this, clock = { now })
        advanceUntilIdle()

        assertEquals(listOf("apps:com.c", "apps:com.b", "apps:com.a"), second.notices.value.map { it.key })
        assertEquals(listOf(null, seenAt, seenAt), second.notices.value.map { it.firstSeenAt })
        assertEquals(1, second.unseenCount.value)
    }
}
