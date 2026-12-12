package com.garulf.overwatch.notify

import com.garulf.overwatch.home.APP_NOT_INSTALLED_MESSAGE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NoticeOpeningTest {
    @Test
    fun rowsThatCannotOpenSayWhy() {
        assertNull(OpenResult.OPENED.message())
        assertEquals(NOTICE_GONE_MESSAGE, OpenResult.GONE.message())
        assertEquals(NOTICE_NO_ACTION_MESSAGE, OpenResult.NO_ACTION.message())
    }

    @Test
    fun uninstalledAppSaysSo() {
        val started = mutableListOf<String>()

        assertEquals(APP_NOT_INSTALLED_MESSAGE, openUnlistedApp({ started += it; false }, "com.example.gone"))
        assertNull(openUnlistedApp({ started += it; true }, "com.example.there"))
        assertEquals(listOf("com.example.gone", "com.example.there"), started)
    }
}
