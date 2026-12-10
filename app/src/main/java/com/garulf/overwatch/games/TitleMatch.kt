package com.garulf.overwatch.games

import com.garulf.overwatch.gamestream.HostApp
import java.text.Normalizer

private val MARKS = Regex("\\p{M}+")
private val DROPPED_SYMBOLS = Regex("[™®©]")
private val NON_ALPHANUMERIC = Regex("[^\\p{L}\\p{N}]+")
private val BIG_PICTURE_TITLES = setOf("steam", "steam big picture", "steam big picture mode", "big picture")

fun normalizeTitle(title: String): String =
    Normalizer.normalize(title, Normalizer.Form.NFD)
        .replace(MARKS, "")
        .lowercase()
        .replace(DROPPED_SYMBOLS, "")
        .replace(NON_ALPHANUMERIC, " ")
        .trim()

fun isBigPictureApp(app: HostApp): Boolean = normalizeTitle(app.title) in BIG_PICTURE_TITLES

fun hostAppKey(app: HostApp): String = "hostapp:" + normalizeTitle(app.title).replace(' ', '-')
