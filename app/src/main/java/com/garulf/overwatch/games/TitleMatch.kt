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

/** Host apps that are tools or launchers rather than games; a store search for them only finds look-alikes. */
private val GENERIC_HOST_TITLES = setOf(
    "desktop", "steam", "steam big picture", "steam big picture mode", "big picture", "terminal", "settings",
    "task manager", "file explorer", "explorer", "browser", "chrome", "firefox", "kodi", "plex", "youtube", "netflix",
    "emulationstation", "retroarch", "lutris", "heroic", "heroic games launcher", "playnite", "moonlight", "sunshine",
)

fun isGenericTitle(title: String): Boolean = normalizeTitle(title) in GENERIC_HOST_TITLES

/** The Steam app id the hits name for [title]: the one hit whose normalized name equals it, none when that is missing or ambiguous. */
fun pickStoreMatch(title: String, items: List<StoreSearchItem>): Int? {
    val wanted = normalizeTitle(title)
    if (wanted.isEmpty()) return null
    return items.filter { normalizeTitle(it.name) == wanted }.map { it.id }.distinct().singleOrNull()
}
