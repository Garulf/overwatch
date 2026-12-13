package com.garulf.overwatch.games.play

import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.StreamTarget
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.gamestream.ServerInfo
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.ui.split.SplitRow
import com.garulf.overwatch.ui.split.SplitTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val portalApp = HostApp("7", "Portal 2", false)
private val bigPictureApp = HostApp("1", "Steam Big Picture", false)
private val portal = SteamGame(620, "Portal 2", 0, 0, null)

private fun info(currentGame: String? = null) =
    ServerInfo("testhost", "11111111-2222-3333-4444-555555555555", "7.1", 47984, null, true, currentGame)

private fun awake(currentGame: String? = null, paired: Boolean = true) = HostState.Awake(info(currentGame), paired)

private fun perGame(steam: SteamGame? = portal) = GameEntry("steam:620", "Portal 2", steam, portalApp, StreamTarget.PerGame(portalApp))

private fun bigPicture() = GameEntry("steam:620", "Portal 2", portal, null, StreamTarget.BigPicture(bigPictureApp))

private fun noTarget(steam: SteamGame? = portal) = GameEntry("steam:620", "Portal 2", steam, null, StreamTarget.None)

private fun ctx(
    host: HostState = awake(),
    canWake: Boolean = true,
    moonlight: Boolean = true,
    steamLink: Boolean = false,
    configured: Boolean = true,
) = GameContext("testhost", configured, host, canWake, moonlight, steamLink)

private fun GameButtonModel.picks() = ui.rows.filterIsInstance<SplitRow.Pick<GameOption>>().map { it.option }

private fun GameButtonModel.actions() = ui.rows.filterIsInstance<SplitRow.Action<GameAction>>().map { it.action }

class GameButtonModelTest {
    @Test
    fun awakePerGameReadsPlay() {
        val model = gameButtonModel(perGame(), ctx(), null, false)
        assertEquals("Play", model.ui.label)
        assertEquals(SplitTone.PLAY, model.ui.tone)
        assertEquals(GameOption.MOONLIGHT, model.ui.default)
        assertEquals("on testhost via Moonlight", model.how)
        assertTrue(model.ui.enabled)
    }

    @Test
    fun asleepWithMacReadsWakeAndPlay() {
        val model = gameButtonModel(perGame(), ctx(host = HostState.Asleep, canWake = true), null, false)
        assertEquals("Wake & Play", model.ui.label)
        assertEquals(SplitTone.PLAY, model.ui.tone)
    }

    @Test
    fun checkingHostReadsPlayNotWakeAndPlay() {
        assertEquals("Play", gameButtonModel(perGame(), ctx(host = HostState.Checking, canWake = true), null, false).ui.label)
    }

    @Test
    fun noPicksMeansNoDivider() {
        val rows = gameButtonModel(perGame(), ctx(moonlight = false), null, false).ui.rows
        assertFalse(SplitRow.Divider in rows)
    }

    @Test
    fun asleepWithoutMacReadsPlay() {
        assertEquals("Play", gameButtonModel(perGame(), ctx(host = HostState.Asleep, canWake = false), null, false).ui.label)
    }

    @Test
    fun runningGameReadsResumeBlue() {
        val model = gameButtonModel(perGame(), ctx(host = awake(currentGame = "7")), null, false)
        assertEquals("Resume", model.ui.label)
        assertEquals(SplitTone.RESUME, model.ui.tone)
    }

    @Test
    fun otherRunningGameStillReadsPlay() {
        assertEquals("Play", gameButtonModel(perGame(), ctx(host = awake(currentGame = "9")), null, false).ui.label)
    }

    @Test
    fun bigPictureRunningStillReadsPlay() {
        val model = gameButtonModel(bigPicture(), ctx(host = awake(currentGame = "1")), null, false)
        assertEquals("Play", model.ui.label)
        assertEquals(SplitTone.PLAY, model.ui.tone)
    }

    @Test
    fun bigPictureHowLine() {
        assertEquals("Steam Big Picture on testhost via Moonlight", gameButtonModel(bigPicture(), ctx(), null, false).how)
    }

    @Test
    fun noTargetNoSteamLinkCantStream() {
        val model = gameButtonModel(noTarget(), ctx(), null, false)
        assertEquals("Can't stream", model.ui.label)
        assertEquals(SplitTone.NEUTRAL, model.ui.tone)
        assertFalse(model.ui.enabled)
        assertNull(model.ui.default)
        assertEquals("Install it on testhost to stream it here.", model.how)
    }

    @Test
    fun unpairedAwakeHostAsksToPair() {
        val unpaired = HostState.Awake(awake().info, paired = false)
        val model = gameButtonModel(noTarget(), ctx(host = unpaired), null, false)
        assertEquals("Pair with testhost in Settings to stream it.", model.how)
    }

    @Test
    fun noHostConfiguredHow() {
        val model = gameButtonModel(noTarget(), ctx(host = HostState.NotSetUp, configured = false), null, false)
        assertEquals("Set up your gaming PC in Settings to stream it.", model.how)
    }

    @Test
    fun moonlightMissingDisablesStream() {
        val model = gameButtonModel(perGame(), ctx(moonlight = false), null, false)
        assertEquals("Can't stream", model.ui.label)
        assertFalse(model.ui.enabled)
        assertEquals("Install Moonlight on this TV to stream it.", model.how)
        assertTrue(model.picks().isEmpty())
        assertFalse(GameAction.OPEN_MOONLIGHT in model.actions())
    }

    @Test
    fun steamLinkRowOnlyWhenInstalled() {
        assertEquals(listOf(GameOption.MOONLIGHT), gameButtonModel(perGame(), ctx(steamLink = false), null, false).picks())
        assertEquals(
            listOf(GameOption.MOONLIGHT, GameOption.STEAM_LINK),
            gameButtonModel(perGame(), ctx(steamLink = true), null, false).picks(),
        )
        assertEquals(emptyList<GameOption>(), gameButtonModel(perGame(steam = null), ctx(steamLink = true), null, false).picks().filter { it == GameOption.STEAM_LINK })
    }

    @Test
    fun storedSteamLinkReadsStream() {
        val model = gameButtonModel(perGame(), ctx(steamLink = true), GameOption.STEAM_LINK, false)
        assertEquals("Stream", model.ui.label)
        assertEquals(SplitTone.PLAY, model.ui.tone)
        assertEquals(GameOption.STEAM_LINK, model.ui.default)
        assertEquals("via Steam Link", model.how)
    }

    @Test
    fun storedOptionNotOfferedFallsBack() {
        val model = gameButtonModel(perGame(), ctx(steamLink = false), GameOption.STEAM_LINK, false)
        assertEquals(GameOption.MOONLIGHT, model.ui.default)
        assertEquals("Play", model.ui.label)
    }

    @Test
    fun wakeRowHiddenWhenAwake() {
        assertFalse(GameAction.WAKE_PC in gameButtonModel(perGame(), ctx(), null, false).actions())
        val asleep = gameButtonModel(perGame(), ctx(host = HostState.Asleep), null, false)
        assertEquals(listOf(GameAction.WAKE_PC, GameAction.OPEN_MOONLIGHT, GameAction.PROPERTIES), asleep.actions())
        assertFalse(GameAction.WAKE_PC in gameButtonModel(perGame(), ctx(host = HostState.Asleep, canWake = false), null, false).actions())
    }

    @Test
    fun rowLabelsAndDividerOrder() {
        val rows = gameButtonModel(perGame(), ctx(host = HostState.Asleep, steamLink = true), null, false).ui.rows
        assertEquals(
            listOf(
                SplitRow.Pick(GameOption.MOONLIGHT, "Stream via Moonlight"),
                SplitRow.Pick(GameOption.STEAM_LINK, "Stream via Steam Link"),
                SplitRow.Divider,
                SplitRow.Action(GameAction.WAKE_PC, "Wake PC only"),
                SplitRow.Action(GameAction.OPEN_MOONLIGHT, "Open Moonlight"),
                SplitRow.Divider,
                SplitRow.Action(GameAction.PROPERTIES, "Properties..."),
            ),
            rows,
        )
    }

    @Test
    fun propertiesAloneWhenNoOtherActions() {
        val rows = gameButtonModel(perGame(), ctx(moonlight = false, steamLink = true), null, false).ui.rows
        assertEquals(listOf<SplitRow<GameOption, GameAction>>(SplitRow.Divider, SplitRow.Action(GameAction.PROPERTIES, "Properties...")), rows.takeLast(2))
        assertFalse(rows.zipWithNext().any { (a, b) -> a == SplitRow.Divider && b == SplitRow.Divider })
    }

    @Test
    fun wakingIsDisabledNeutral() {
        val model = gameButtonModel(perGame(), ctx(host = HostState.Asleep), null, waking = true)
        assertEquals("Waking testhost...", model.ui.label)
        assertEquals(SplitTone.NEUTRAL, model.ui.tone)
        assertFalse(model.ui.enabled)
        assertEquals("", model.how)
    }

    @Test
    fun runningGameCanBeStopped() {
        assertTrue(gameButtonModel(perGame(), ctx(host = awake(currentGame = "7")), null, false).ui.stoppable)
    }

    @Test
    fun idleOrOtherGameCannotBeStopped() {
        assertFalse(gameButtonModel(perGame(), ctx(), null, false).ui.stoppable)
        assertFalse(gameButtonModel(perGame(), ctx(host = awake(currentGame = "9")), null, false).ui.stoppable)
    }

    @Test
    fun bigPictureSessionIsNotThisGameSoItCannotBeStoppedHere() {
        assertFalse(gameButtonModel(bigPicture(), ctx(host = awake(currentGame = "1")), null, false).ui.stoppable)
    }

    @Test
    fun stoppingReadsStoppingAndWaits() {
        val model = gameButtonModel(perGame(), ctx(host = awake(currentGame = "7")), null, waking = false, stopping = true)
        assertEquals("Stopping...", model.ui.label)
        assertEquals(SplitTone.NEUTRAL, model.ui.tone)
        assertFalse(model.ui.enabled)
        assertFalse(model.ui.stoppable)
        assertEquals("on testhost via Moonlight", model.how)
    }

    @Test
    fun runningGameResumesThroughMoonlightOverASteamLinkDefault() {
        val model = gameButtonModel(perGame(), ctx(host = awake(currentGame = "7"), steamLink = true), GameOption.STEAM_LINK, false)
        assertEquals("Resume", model.ui.label)
        assertEquals(GameOption.MOONLIGHT, model.ui.default)
        assertTrue(model.ui.stoppable)
    }
}
