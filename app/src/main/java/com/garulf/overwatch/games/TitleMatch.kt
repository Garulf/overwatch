package com.garulf.overwatch.games

import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.steam.StoreSearchItem
import java.text.Normalizer

private val MARKS = Regex("\\p{InCombiningDiacriticalMarks}+")
private val DROPPED_SYMBOLS = Regex("[™®©]")
private val NON_ALPHANUMERIC = Regex("[^\\p{L}\\p{N}]+")
private val BIG_PICTURE_TITLES = setOf("steam", "steam big picture", "steam big picture mode", "big picture")

fun normalizeTitle(title: String): String =
    Normalizer.normalize(title, Normalizer.Form.NFD)
        .replace(MARKS, "")
        .let { Normalizer.normalize(it, Normalizer.Form.NFC) }
        .lowercase()
        .replace(DROPPED_SYMBOLS, "")
        .replace(NON_ALPHANUMERIC, " ")
        .trim()

fun isBigPictureApp(app: HostApp): Boolean = normalizeTitle(app.title) in BIG_PICTURE_TITLES

fun hostAppKey(app: HostApp): String =
    "hostapp:" + normalizeTitle(app.title).ifEmpty { "id-${app.appId}" }.replace(' ', '-')

/** Host apps whose title normalizes to nothing never match a Steam game; they are told apart by app id. */
internal fun hostAppIdentity(app: HostApp): String = normalizeTitle(app.title).ifEmpty { "\u0000${app.appId}" }

private val EDITION_SUFFIX = Regex(
    " (?:(?:the|game of the year|goty|complete|definitive|deluxe|ultimate|gold|enhanced|special|standard|premium|collector s|anniversary|director s) )*(?:edition|cut)$",
)

/** Drops a trailing "Complete Edition" style suffix from an already normalized title. */
fun stripEdition(normalized: String): String = normalized.replace(EDITION_SUFFIX, "")

/** The Steam app id the store hit list names for [title]: an exact name, else the top app when only an edition suffix differs. */
fun pickStoreMatch(title: String, items: List<StoreSearchItem>): Int? {
    val wanted = normalizeTitle(title)
    if (wanted.isEmpty()) return null
    val apps = items.filter { it.type == "app" }
    apps.firstOrNull { normalizeTitle(it.name) == wanted }?.let { return it.id }
    val top = apps.firstOrNull() ?: return null
    return top.id.takeIf { stripEdition(normalizeTitle(top.name)) == stripEdition(wanted) }
}
