package com.garulf.overwatch.quick

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.steamEntry
import com.garulf.overwatch.shelf.GameShelfEntry
import com.garulf.overwatch.shelf.ShelfEntry
import com.garulf.overwatch.shell.Page
import org.junit.Assert.assertEquals
import org.junit.Test

class SwitcherPickTest {
    @Test
    fun appsLaunchFromTheOverlay() {
        val app = LaunchableApp("com.example.tv", "Main", "Example", true)
        assertEquals(SwitcherPick.Launch(app), switcherPick(ShelfEntry(app, 1L, true)))
    }

    @Test
    fun androidGamesOpenTheirPageInOverwatch() {
        val game = LaunchableApp("com.example.game", "Main", "Game", true, isGame = true)
        assertEquals(SwitcherPick.Open(Page.AndroidGame("com.example.game")), switcherPick(ShelfEntry(game, 1L, true)))
    }

    @Test
    fun steamGamesOpenTheirPageInOverwatch() {
        assertEquals(SwitcherPick.Open(Page.Game("steam:620")), switcherPick(GameShelfEntry(steamEntry(620), lastUsedAt = 1)))
    }
}
