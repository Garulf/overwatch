package com.garulf.overwatch.games.ui

import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.ui.formatStatDate
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.math.BigDecimal
import java.math.RoundingMode

private const val MINUTES_PER_HOUR = 60
private val MIN_TWO_WEEKS = BigDecimal("0.1")

private fun hours(minutes: Int): BigDecimal =
    BigDecimal(minutes).divide(BigDecimal(MINUTES_PER_HOUR), 1, RoundingMode.HALF_UP)

/** Steam's play time as stat-column text: null when never played. */
fun formatPlayTime(minutes: Int): String? = when {
    minutes <= 0 -> null
    minutes == 1 -> "1 minute"
    minutes < MINUTES_PER_HOUR -> "$minutes minutes"
    else -> "${hours(minutes).toPlainString()} hours"
}

/** The shelf and Properties form of the last two weeks, never below 0.1. */
fun formatTwoWeeks(minutes: Int): String = "${hours(minutes).max(MIN_TWO_WEEKS).toPlainString()} HRS"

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

/** The line under the focused capsule on the Games screen; null when there is no Steam record to read. */
fun gameStatLine(game: SteamGame?, now: Instant, zone: ZoneId): String? = when {
    game == null -> null
    game.playtime2WeeksMin > 0 -> "LAST TWO WEEKS: ${formatTwoWeeks(game.playtime2WeeksMin)}"
    game.lastPlayedAt != null -> "LAST PLAYED ${relativeDay(game.lastPlayedAt, now, zone)}"
    game.playtimeForeverMin > 0 -> null
    else -> NOT_PLAYED_YET
}

internal const val NOT_PLAYED_YET = "NOT PLAYED YET"

private const val RELATIVE_DAYS_LIMIT = 30L

private fun relativeDay(epochMs: Long, now: Instant, zone: ZoneId): String {
    val days = ChronoUnit.DAYS.between(Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate(), now.atZone(zone).toLocalDate())
    return when {
        days <= 0 -> "TODAY"
        days == 1L -> "YESTERDAY"
        days <= RELATIVE_DAYS_LIMIT -> "$days DAYS AGO"
        else -> formatStatDate(epochMs, now, zone).uppercase()
    }
}

fun gameCountLabel(count: Int): String = if (count == 1) "1 game" else "$count games"

/** The LAST PLAYED column: null (so the column is left out) when Steam has no date for the game. */
fun lastPlayedStat(game: SteamGame?, now: Instant, zone: ZoneId): String? =
    game?.lastPlayedAt?.let { formatStatDate(it, now, zone) }
