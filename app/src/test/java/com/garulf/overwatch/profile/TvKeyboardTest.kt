package com.garulf.overwatch.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TvKeyboardTest {
    private val phone = "com.google.android.tv.remote.service/.ImeBridgeService"
    private val gboard = "com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME"
    private val other = "example.keyboard/.TvKeyboard"

    @Test
    fun restoresEnabledGboardAfterSwitchToPhoneBridge() {
        assertEquals(gboard, tvKeyboardFor(phone) { listOf(other, phone, gboard) })
    }

    @Test
    fun keepsPhoneBridgeWhenGboardIsUnavailable() {
        assertNull(tvKeyboardFor(phone) { listOf(other, phone) })
    }

    @Test
    fun leavesWorkingKeyboardsAndUninitializedSessionsAlone() {
        for (selection in listOf(gboard, other, null)) {
            assertNull(tvKeyboardFor(selection) { error("No keyboard lookup needed") })
        }
    }
}
