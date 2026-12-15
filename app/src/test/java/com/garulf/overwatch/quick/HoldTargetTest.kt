package com.garulf.overwatch.quick

import org.junit.Assert.assertEquals
import org.junit.Test

class HoldTargetTest {
    @Test
    fun overOtherAppsShowsTheOverlay() {
        assertEquals(HoldTarget.OVERLAY, holdTarget(overlayShowing = false, launcherVisible = false))
    }

    @Test
    fun inOverwatchOpensItsOwnPanel() {
        assertEquals(HoldTarget.LAUNCHER_PANEL, holdTarget(overlayShowing = false, launcherVisible = true))
    }

    @Test
    fun holdingAgainClosesTheOverlay() {
        assertEquals(HoldTarget.CLOSE_OVERLAY, holdTarget(overlayShowing = true, launcherVisible = false))
        assertEquals(HoldTarget.CLOSE_OVERLAY, holdTarget(overlayShowing = true, launcherVisible = true))
    }
}
