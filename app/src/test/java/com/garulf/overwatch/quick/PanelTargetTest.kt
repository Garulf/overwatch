package com.garulf.overwatch.quick

import org.junit.Assert.assertEquals
import org.junit.Test

class PanelTargetTest {
    @Test
    fun overOtherAppsShowsTheOverlay() {
        assertEquals(PanelTarget.OVERLAY, panelTarget(overlayShowing = false, launcherVisible = false))
    }

    @Test
    fun inOverwatchOpensItsOwnPanel() {
        assertEquals(PanelTarget.LAUNCHER_PANEL, panelTarget(overlayShowing = false, launcherVisible = true))
    }

    @Test
    fun holdingAgainClosesTheOverlay() {
        assertEquals(PanelTarget.CLOSE_OVERLAY, panelTarget(overlayShowing = true, launcherVisible = false))
        assertEquals(PanelTarget.CLOSE_OVERLAY, panelTarget(overlayShowing = true, launcherVisible = true))
    }
}
