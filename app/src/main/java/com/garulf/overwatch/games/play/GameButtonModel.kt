package com.garulf.overwatch.games.play

import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.StreamTarget
import com.garulf.overwatch.games.targetApp
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.ui.split.SplitButtonUi
import com.garulf.overwatch.ui.split.SplitRow
import com.garulf.overwatch.ui.split.SplitTone

const val GAME_CHOICES_TITLE = "Play from"

enum class GameOption { MOONLIGHT, STEAM_LINK }

enum class GameAction { STREAM_VIA_MOONLIGHT_APP, WAKE_PC, OPEN_MOONLIGHT, PROPERTIES }

data class GameContext(
    val hostName: String,
    val hostConfigured: Boolean,
    val host: HostState,
    val canWake: Boolean,
    val moonlightInstalled: Boolean,
    val steamLinkInstalled: Boolean,
    val streamInOverwatch: Boolean = false,
)

data class GameButtonModel(val ui: SplitButtonUi<GameOption, GameAction>, val how: String)

fun gameButtonModel(
    entry: GameEntry,
    ctx: GameContext,
    stored: GameOption?,
    waking: Boolean,
    stopping: Boolean = false,
): GameButtonModel {
    val picks = picks(entry, ctx)
    val running = GameOption.MOONLIGHT in picks && isRunning(entry, ctx.host)
    val default = if (running) GameOption.MOONLIGHT else picks.firstOrNull { it == stored } ?: picks.firstOrNull()
    val rows = rows(picks, ctx)
    return when {
        waking || ctx.host is HostState.Waking ->
            model("Waking ${ctx.hostName}...", SplitTone.NEUTRAL, default, rows, how = "", enabled = false)
        stopping -> model("Stopping...", SplitTone.NEUTRAL, default, rows, moonlightHow(entry, ctx), enabled = false)
        running -> model("Resume", SplitTone.RESUME, default, rows, moonlightHow(entry, ctx), stoppable = true)
        default == GameOption.MOONLIGHT -> moonlightModel(entry, ctx, rows)
        default == GameOption.STEAM_LINK -> model("Stream", SplitTone.PLAY, default, rows, "via Steam Link")
        else -> model("Can't stream", SplitTone.NEUTRAL, null, rows, cantStreamHow(entry, ctx), enabled = false)
    }
}

private fun picks(entry: GameEntry, ctx: GameContext): List<GameOption> = buildList {
    if (entry.target != StreamTarget.None && (ctx.moonlightInstalled || ctx.streamInOverwatch)) add(GameOption.MOONLIGHT)
    if (ctx.steamLinkInstalled && entry.steam != null) add(GameOption.STEAM_LINK)
}

private fun rows(picks: List<GameOption>, ctx: GameContext): List<SplitRow<GameOption, GameAction>> = buildList {
    if (GameOption.MOONLIGHT in picks) add(SplitRow.Pick(GameOption.MOONLIGHT, if (ctx.streamInOverwatch) "Stream in Overwatch" else "Stream via Moonlight"))
    if (GameOption.STEAM_LINK in picks) add(SplitRow.Pick(GameOption.STEAM_LINK, "Stream via Steam Link"))
    if (GameOption.MOONLIGHT in picks && ctx.streamInOverwatch && ctx.moonlightInstalled) {
        add(SplitRow.Action(GameAction.STREAM_VIA_MOONLIGHT_APP, "Stream via Moonlight app"))
    }
    if (picks.isNotEmpty()) add(SplitRow.Divider)
    if (ctx.canWake && ctx.host !is HostState.Awake) add(SplitRow.Action(GameAction.WAKE_PC, "Wake PC only"))
    if (ctx.moonlightInstalled) add(SplitRow.Action(GameAction.OPEN_MOONLIGHT, "Open Moonlight"))
    if (isNotEmpty() && last() !is SplitRow.Divider) add(SplitRow.Divider)
    add(SplitRow.Action(GameAction.PROPERTIES, "Properties..."))
}

private fun moonlightModel(entry: GameEntry, ctx: GameContext, rows: List<SplitRow<GameOption, GameAction>>): GameButtonModel {
    val label = if (ctx.host == HostState.Asleep && ctx.canWake) "Wake & Play" else "Play"
    return model(label, SplitTone.PLAY, GameOption.MOONLIGHT, rows, moonlightHow(entry, ctx))
}

private fun moonlightHow(entry: GameEntry, ctx: GameContext): String {
    val via = if (ctx.streamInOverwatch) "" else " via Moonlight"
    return when (entry.target) {
        is StreamTarget.BigPicture -> "Steam Big Picture on ${ctx.hostName}$via"
        else -> "on ${ctx.hostName}$via"
    }
}

private fun isRunning(entry: GameEntry, host: HostState): Boolean =
    entry.target is StreamTarget.PerGame && host is HostState.Awake && host.info.currentGame == entry.targetApp?.appId

private fun cantStreamHow(entry: GameEntry, ctx: GameContext): String = when {
    entry.target != StreamTarget.None && !ctx.moonlightInstalled && !ctx.streamInOverwatch -> "Install Moonlight on this TV to stream it."
    !ctx.hostConfigured -> "Set up your gaming PC in Settings to stream it."
    ctx.host is HostState.Awake && !ctx.host.paired -> pairHow(ctx.hostName)
    else -> "Install it on ${ctx.hostName} to stream it here."
}

private fun model(
    label: String,
    tone: SplitTone,
    default: GameOption?,
    rows: List<SplitRow<GameOption, GameAction>>,
    how: String,
    enabled: Boolean = true,
    stoppable: Boolean = false,
) = GameButtonModel(SplitButtonUi(label, tone, default, rows, enabled, stoppable), how)

fun pairHow(hostName: String) = "Pair with $hostName in Settings to stream it."
