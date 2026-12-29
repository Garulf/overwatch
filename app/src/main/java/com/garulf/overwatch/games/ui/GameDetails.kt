package com.garulf.overwatch.games.ui

import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.gamesBySameDeveloper
import com.garulf.overwatch.games.isBigPictureApp
import com.garulf.overwatch.games.normalizeTitle
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.games.similarGames
import com.garulf.overwatch.steam.ControllerSupport
import com.garulf.overwatch.steam.SteamStoreInfo
import com.garulf.overwatch.ui.DetailRow
import com.garulf.overwatch.ui.detailRows
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

const val MORE_LIKE_THIS_IN_LIBRARY = "More like this in your library"
private const val SHOWN_TAGS = 4
private val DATE_FORMAT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

/** A row of games available in the library or on the paired PC. */
data class GameSection(val key: String, val title: String, val entries: List<GameEntry>)

fun gameDetailRows(info: SteamStoreInfo?, tagNames: Map<Int, String>, zone: ZoneId = ZoneId.systemDefault()): List<DetailRow> {
    info ?: return emptyList()
    return detailRows(
        "Developer" to info.developers.joinToString(", "),
        "Publisher" to info.publishers.joinToString(", "),
        "Franchise" to info.franchises.joinToString(", "),
        "Released" to info.releasedAt?.let { Instant.ofEpochMilli(it).atZone(zone).format(DATE_FORMAT) },
        "Reviews" to reviewsText(info),
        "Tags" to info.tags.mapNotNull { tagNames[it.tagId] }.take(SHOWN_TAGS).joinToString(", "),
        "Controller" to when (info.controller) {
            ControllerSupport.FULL -> "Full support"
            ControllerSupport.PARTIAL -> "Partial"
            null -> null
        },
    )
}

internal fun reviewsText(info: SteamStoreInfo): String? {
    val percent = info.reviewPercent?.let { "$it%" }
    return listOfNotNull(percent, info.reviewLabel).joinToString(" ").ifEmpty { null }
}

fun gameSections(entry: GameEntry, info: SteamStoreInfo, library: List<GameEntry>, infos: Map<Int, SteamStoreInfo>): List<GameSection> {
    val similar = similarGames(entry, info, library, infos)
    val sameDeveloper = gamesBySameDeveloper(entry, info, library, infos, shown = similar)
    return listOfNotNull(
        similar.takeIf { it.isNotEmpty() }?.let { GameSection("similar", MORE_LIKE_THIS_IN_LIBRARY, it) },
        sameDeveloper.takeIf { it.isNotEmpty() }?.let { GameSection("developer", "Also by ${info.developers.first()}", it) },
    )
}

internal fun otherHostApps(entry: GameEntry, library: List<GameEntry>): List<GameSection> {
    if (entry.steam != null || entry.hostApp == null) return emptyList()
    val others = library.filter { it.key != entry.key && it.hostApp != null }
    return if (others.isEmpty()) emptyList() else listOf(GameSection("host", "More on this PC", others))
}

internal fun sessionSummary(entry: GameEntry, state: GameUiState): String? {
    val app = entry.hostApp ?: return null
    val pc = state.hostName
    return when (val host = state.host) {
        HostState.Checking -> "Checking whether $pc is available."
        HostState.Waking -> "Waiting for $pc to wake up."
        HostState.Asleep -> "Moonlight needs $pc to be awake to start a stream."
        HostState.NotSetUp -> null
        is HostState.Awake -> when {
            !host.paired -> null
            host.info.currentGame == app.appId -> "${app.title} is running on $pc. Resume to reconnect to the current session."
            host.info.currentGame != null -> "${state.runningTitle ?: "Another app"} is running on $pc. Switching apps may end that session."
            isBigPictureApp(app) -> "Open Steam Big Picture on $pc and choose a game with your controller."
            normalizeTitle(app.title) == "desktop" -> "Stream the desktop of $pc to access its apps and files from this TV."
            else -> "No active session on $pc."
        }
    }
}
