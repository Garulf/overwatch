package com.garulf.overwatch.games.ui

import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.gamesBySameDeveloper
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

/** A row of owned games under a game page's first screen. */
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

private fun reviewsText(info: SteamStoreInfo): String? {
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
