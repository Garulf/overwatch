package com.garulf.overwatch.games.ui

import com.garulf.overwatch.games.ArtPin
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.isBigPictureApp
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.ui.formatStatDate
import com.garulf.overwatch.ui.formatTwoWeeks
import com.garulf.overwatch.ui.hoursOf
import java.time.Instant
import java.time.ZoneId

/** Steam's play time as stat-column text: null when never played. */
fun formatPlayTime(minutes: Int): String? = when {
    minutes <= 0 -> null
    minutes == 1 -> "1 minute"
    minutes < 60 -> "$minutes minutes"
    else -> "${hoursOf(minutes).toPlainString()} hours"
}

/** What a typed Steam app id means: nothing typed is the automatic match, 0 is no art, digits pin an app, anything else is refused. */
sealed interface SteamIdInput {
    data object Clear : SteamIdInput
    data object None : SteamIdInput
    data class Pin(val appId: Int) : SteamIdInput
    data object Invalid : SteamIdInput
}

fun parseSteamIdInput(text: String): SteamIdInput {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return SteamIdInput.Clear
    val id = trimmed.takeIf { it.all(Char::isDigit) }?.toIntOrNull() ?: return SteamIdInput.Invalid
    return if (id == 0) SteamIdInput.None else SteamIdInput.Pin(id)
}

private const val NONE = "None"

fun propertyRows(entry: GameEntry): List<Pair<String, String>> = listOf(
    "Steam App ID" to (entry.steam?.appId?.toString() ?: NONE),
    "Host app" to (entry.hostApp?.let { "${it.title} (ID ${it.appId})" } ?: NONE),
    "Total play time" to (entry.steam?.playtimeForeverMin?.let(::formatPlayTime) ?: NONE),
    "Last two weeks" to (entry.steam?.playtime2WeeksMin?.takeIf { it > 0 }?.let(::formatTwoWeeks) ?: NONE),
)

/** The GAMING PC stat: null when no host is set up, so the column is left out. */
fun gamingPcStat(host: HostState): String? = when (host) {
    HostState.NotSetUp -> null
    HostState.Checking -> "Checking"
    HostState.Asleep -> "Asleep"
    HostState.Waking -> "Waking"
    is HostState.Awake -> when {
        !host.paired -> "Not paired"
        host.info.currentGame != null -> "Streaming"
        else -> "Awake"
    }
}

/** The LAST PLAYED column: null (so the column is left out) when Steam has no date for the game. */
fun lastPlayedStat(game: SteamGame?, now: Instant, zone: ZoneId): String? =
    game?.lastPlayedAt?.let { formatStatDate(it, now, zone) }

/** The art-id field for a host app Steam did not match by name; owned games already know their id. */
fun steamArtField(entry: GameEntry, pin: (ArtPin) -> Unit): SteamArtField? =
    if (entry.hostApp == null || entry.steam != null || isBigPictureApp(entry.hostApp)) null
    else SteamArtField(entry.artAppId?.toString().orEmpty()) { input ->
        when (input) {
            SteamIdInput.Clear -> pin(ArtPin.Automatic)
            SteamIdInput.None -> pin(ArtPin.NoArt)
            is SteamIdInput.Pin -> pin(ArtPin.App(input.appId))
            SteamIdInput.Invalid -> Unit
        }
    }
