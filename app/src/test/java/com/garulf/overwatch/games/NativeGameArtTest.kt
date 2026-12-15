package com.garulf.overwatch.games

import com.garulf.overwatch.apps.LaunchableApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NativeGameArtTest {
    private fun game(label: String) = NativeGame(LaunchableApp("pkg", "Main", label, isLeanback = true, isGame = true))

    @Test
    fun matchesHeroAndLogoOnTheLabel() {
        assertEquals(SteamGridArt("Asphalt 9", GridKind.HERO), game("Asphalt 9").gridArt(GridKind.HERO))
        assertEquals(SteamGridArt("Asphalt 9", GridKind.LOGO), game("Asphalt 9").gridArt(GridKind.LOGO))
    }

    @Test
    fun anyAppMatchesCoverArtOnItsLabel() {
        val app = LaunchableApp("pkg", "Main", "Asphalt 9", isLeanback = true)
        assertEquals(SteamGridArt("Asphalt 9", GridKind.COVER), app.gridArt(GridKind.COVER))
    }

    @Test
    fun genericOrBlankLabelsGetNoArt() {
        assertNull(game("RetroArch").gridArt(GridKind.HERO))
        assertNull(game("  ").gridArt(GridKind.LOGO))
    }
}
