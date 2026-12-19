package com.garulf.overwatch.sync.data

import com.garulf.overwatch.profile.PickerRule
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.update.UpdatePrefs
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncCoverageTest {
    private fun fields(type: Class<*>) = type.declaredFields
        .filterNot { it.isSynthetic || Modifier.isStatic(it.modifiers) }.map { it.name }.toSet()

    @Test
    fun everyLauncherSettingIsSyncedOrPerTv() {
        assertEquals(fields(LauncherSettings::class.java), SYNCED_SETTINGS + PER_TV_SETTINGS)
        assertTrue((SYNCED_SETTINGS intersect PER_TV_SETTINGS).isEmpty())
    }

    @Test
    fun tvSyncSwitchStaysOnThisTv() {
        assertFalse("tvSyncEnabled" in fields(LauncherSettings::class.java))
        assertFalse("tvSyncEnabled" in SYNCED_SETTINGS)
    }

    @Test
    fun everyUpdatePrefIsSyncedOrPerTv() {
        assertEquals(fields(UpdatePrefs::class.java), SYNCED_UPDATE_PREFS + PER_TV_UPDATE_PREFS)
        assertTrue((SYNCED_UPDATE_PREFS intersect PER_TV_UPDATE_PREFS).isEmpty())
    }

    @Test
    fun verifyFieldRejectsBadNewValues() {
        verifyField(PICKER_RULE, PickerRule.EVERY_WAKE.name)
        verifyField(LOCKED_AREAS, "")
        verifyField(LOCKED_AREAS, "BACKUP,DEVICE")
        verifyField(LOCKED_AREAS, "BACKUP,ZZ_FROM_A_NEWER_BUILD")
        verifyField(UPDATE_INTERVAL, "60")
        verifyField(BUILT_IN_PLEX_PLAYER, "true")
        verifyField(CAN_CHANGE_SETTINGS, "false")
        verifyField(STATUS_BAR, "{\"opacity\":50}")
        verifyField(STREAMING, "{\"client\":\"OVERWATCH\"}")
        val bad = listOf(
            PICKER_RULE to "SOMETIMES",
            LOCKED_AREAS to "DEVICE,BACKUP",
            LOCKED_AREAS to "nope",
            UPDATE_INTERVAL to "61",
            BUILT_IN_PLEX_PLAYER to "yes",
            UPDATE_AUTO_INSTALL to null,
            STATUS_BAR to "{\"opacity\":250}",
            STREAMING to "{\"client\":\"NOPE\"}",
            CAN_CHANGE_SETTINGS to null,
        )
        for ((key, value) in bad) {
            assertThrows(IllegalArgumentException::class.java) { verifyField(key, value) }
        }
    }
}
