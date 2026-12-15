package com.garulf.overwatch

import com.garulf.overwatch.quick.ACTION_OPEN_QUICK_SETTINGS
import com.garulf.overwatch.shell.QuickTab
import com.garulf.overwatch.shell.ShellEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShellIntentTest {
    @Test
    fun holdHomeIntentOpensQuickSettings() {
        assertEquals(
            ShellEvent.OpenQuickAccess(QuickTab.QUICK_SETTINGS),
            shellEventForIntent(ACTION_OPEN_QUICK_SETTINGS, isHome = false, pickerVisible = false),
        )
    }

    @Test
    fun profilePickerKeepsQuickSettingsClosed() {
        assertNull(shellEventForIntent(ACTION_OPEN_QUICK_SETTINGS, isHome = false, pickerVisible = true))
    }

    @Test
    fun homeIntentStillGoesHome() {
        assertEquals(ShellEvent.HomeIntent, shellEventForIntent("android.intent.action.MAIN", isHome = true, pickerVisible = false))
    }

    @Test
    fun otherIntentsDoNothing() {
        assertNull(shellEventForIntent("android.intent.action.MAIN", isHome = false, pickerVisible = false))
    }
}
