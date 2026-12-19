package com.garulf.overwatch.games.ui

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.GameLists
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.NativeGame
import com.garulf.overwatch.games.StreamTarget
import com.garulf.overwatch.games.play.GameContext
import com.garulf.overwatch.games.play.gameButtonModel
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.gamestream.ServerInfo
import com.garulf.overwatch.ui.modal.MenuActionStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TileMenuTest {
    private val shortcut = HostApp("7", "Portal 2", false)
    private val entry = GameEntry("hostapp:portal-2", shortcut.title, null, shortcut, StreamTarget.PerGame(shortcut))
    private val app = LaunchableApp("example.player", "Main", "Player", true)

    private fun menu(host: HostState, lists: GameLists = GameLists(), moonlight: Boolean = true): TileMenu {
        val context = GameContext("PC", true, host, canWake = true, moonlightInstalled = moonlight, steamLinkInstalled = false)
        return tileMenu(TileItem(entry), lists, emptyList(), gameButtonModel(entry, context, stored = null, waking = false))
    }

    @Test
    fun sleepingHostOffersWakeAndPlayAndKeepsHostActionsUnderManage() {
        val menu = menu(HostState.Asleep)
        assertEquals(
            listOf(
                listOf("Wake & Play"),
                listOf("Change SteamGridDB Artwork", "Add to Favorites", "Manage"),
                listOf("Properties..."),
            ),
            menu.groups.map { group -> group.map { it.label } },
        )
        assertEquals(MenuActionStyle.PLAY, menu.groups.first().single().style)
        assertEquals(MenuActionStyle.SUBMENU, menu.groups[1].last().style)
        assertEquals(
            listOf(TileAction.WAKE, TileAction.MOONLIGHT, TileAction.HIDE),
            menu.submenus.getValue(TileAction.MANAGE).map { it.value },
        )
    }

    @Test
    fun onlyTheRunningShortcutGetsStopAndAnAwakeHostDoesNotOfferWake() {
        val info = ServerInfo("PC", "id", "7.1", 47984, null, true, shortcut.appId)
        val running = menu(HostState.Awake(info, true))
        val first = running.groups.first().single()
        assertEquals(TileAction.STOP, first.value)
        assertEquals("Stop", first.label)
        assertEquals(MenuActionStyle.STOP, first.style)
        assertEquals(
            listOf(TileAction.MOONLIGHT, TileAction.HIDE),
            running.submenus.getValue(TileAction.MANAGE).map { it.value },
        )
        val other = menu(HostState.Awake(info.copy(currentGame = "42"), true))
        assertEquals(TileAction.PLAY, other.groups.first().single().value)
    }

    @Test
    fun unavailableGamesKeepArtworkAndOfferToRemoveExistingFlags() {
        val lists = GameLists(favorites = setOf(entry.key), hidden = setOf(entry.key))
        val menu = menu(HostState.Asleep, lists, moonlight = false)
        assertEquals(
            listOf(CHANGE_ARTWORK, "Remove from Favorites", "Manage", "Properties..."),
            menu.groups.flatten().map { it.label },
        )
        assertEquals(listOf("Wake PC only", "Remove from Hidden"), menu.submenus.getValue(TileAction.MANAGE).map { it.label })
    }

    @Test
    fun ordinaryAppsOfferPinAndOnlyTheMovesPossibleInThePinnedRow() {
        val item = TileItem(app)
        assertEquals(listOf(GridKind.HEADER, GridKind.COVER), item.kinds)
        val unpinned = tileMenu(item, GameLists(), emptyList())
        assertEquals(
            listOf("Launch", CHANGE_ARTWORK, "Pin to Home", "Manage", "Properties..."),
            unpinned.groups.flatten().map { it.label },
        )
        assertEquals(listOf("Hide"), unpinned.submenus.getValue(TileAction.MANAGE).map { it.label })
        val pinned = tileMenu(item, GameLists(), listOf(app.packageName, "other"))
        assertTrue(pinned.groups.flatten().any { it.value == TileAction.PIN && it.label == "Unpin" })
        assertEquals(listOf(TileAction.RIGHT, TileAction.HIDE), pinned.submenus.getValue(TileAction.MANAGE).map { it.value })
    }

    @Test
    fun removeFromRecentIsSeparateFromHideForBothAppsAndGames() {
        for (tile in listOf(TileItem(app), TileItem(entry))) {
            val recent = tile.copy(removeRecent = {})
            assertTrue(tileMenu(recent, GameLists(), emptyList()).groups.flatten().any { it.value == TileAction.REMOVE_RECENT })
            assertTrue(tileMenu(tile, GameLists(), emptyList()).groups.flatten().none { it.value == TileAction.REMOVE_RECENT })
        }
    }

    @Test
    fun nativeGamesShareTheSameOptionsAndArtworkAcrossBothLibraries() {
        val game = NativeGame(app.copy(isGame = true))
        val item = TileItem(game)
        assertEquals(TileItem(game.app), item)
        assertEquals(GridKind.entries, item.kinds)
        val menu = tileMenu(item, GameLists(), listOf("other", app.packageName))
        assertEquals(
            listOf("Play", CHANGE_ARTWORK, "Add to Favorites", "Unpin", "Manage", "Properties..."),
            menu.groups.flatten().map { it.label },
        )
        assertEquals(listOf("Move left", "Hide this game"), menu.submenus.getValue(TileAction.MANAGE).map { it.label })
    }
}
