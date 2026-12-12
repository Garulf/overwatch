package com.garulf.overwatch.notify

import android.app.Application
import android.app.Notification
import android.os.Process
import android.service.notification.StatusBarNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

const val CHAT_PACKAGE = "com.example.chat"
private const val OWN_PACKAGE = "com.garulf.overwatch"

internal fun madeUpNotification(
    pkg: String = CHAT_PACKAGE,
    id: Int = 7,
    postTime: Long = 5_000L,
    configure: Notification.Builder.() -> Unit = { setContentTitle("Made-up title").setContentText("Made-up body") },
): StatusBarNotification {
    val notification = Notification.Builder(RuntimeEnvironment.getApplication(), "made-up")
        .setSmallIcon(android.R.drawable.ic_dialog_info)
        .apply(configure)
        .build()
    return StatusBarNotification(pkg, pkg, id, null, 10_123, 0, 0, notification, Process.myUserHandle(), postTime)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SystemNoticeMapperTest {
    private fun StatusBarNotification.map() = toNoticeOrNull(OWN_PACKAGE) { "Chat app" }

    @Test
    fun mapsTitleBodyPackageAndKey() {
        val sbn = madeUpNotification()

        val notice = sbn.map()

        assertEquals(sbn.key, notice?.key)
        assertEquals(NoticeFamily.SYSTEM, notice?.family)
        assertEquals("Made-up title", notice?.title)
        assertEquals("Made-up body", notice?.body)
        assertEquals(CHAT_PACKAGE, notice?.packageName)
        assertEquals(5_000L, notice?.postedAt)
        assertNull(notice?.firstSeenAt)
        assertEquals(NoticeTarget.SystemIntent(sbn.key), notice?.target)
    }

    @Test
    fun prefersBigText() {
        val sbn = madeUpNotification {
            setContentTitle("Made-up title")
            setContentText("Short made-up body")
            setStyle(Notification.BigTextStyle().bigText("Long made-up body"))
        }

        assertEquals("Long made-up body", sbn.map()?.body)
    }

    @Test
    fun fallsBackToAppLabelWithoutText() {
        val sbn = madeUpNotification { setContentTitle("Made-up title") }

        assertEquals("Chat app", sbn.map()?.body)
    }

    @Test
    fun skipsOngoing() {
        assertNull(madeUpNotification { setContentTitle("Made-up title").setOngoing(true) }.map())
    }

    @Test
    fun skipsForegroundService() {
        val sbn = madeUpNotification()
        sbn.notification.flags = sbn.notification.flags or Notification.FLAG_FOREGROUND_SERVICE

        assertNull(sbn.map())
    }

    @Test
    fun skipsGroupSummary() {
        assertNull(madeUpNotification { setContentTitle("Made-up title").setGroup("g").setGroupSummary(true) }.map())
    }

    @Test
    fun skipsTransportCategory() {
        assertNull(madeUpNotification { setContentTitle("Made-up title").setCategory(Notification.CATEGORY_TRANSPORT) }.map())
    }

    @Test
    fun skipsMediaStyle() {
        assertNull(madeUpNotification { setContentTitle("Made-up title").setStyle(Notification.MediaStyle()) }.map())
    }

    @Test
    fun skipsEmptyTitle() {
        assertNull(madeUpNotification { setContentText("Made-up body") }.map())
        assertNull(madeUpNotification { setContentTitle("  ").setContentText("Made-up body") }.map())
    }

    @Test
    fun skipsOwnPackage() {
        assertNull(madeUpNotification(pkg = OWN_PACKAGE).map())
    }
}
