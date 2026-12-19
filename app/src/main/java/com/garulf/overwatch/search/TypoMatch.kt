package com.garulf.overwatch.search

internal fun matchesTypo(title: String, query: String): Boolean {
    if (' ' in query) return oneEditApart(title, 0, title.length, query)
    var start = 0
    while (start < title.length) {
        val end = title.indexOf(' ', start).let { if (it < 0) title.length else it }
        if (oneEditApart(title, start, end, query)) return true
        start = end + 1
    }
    return false
}

/** After the first mismatch, only a single insertion, deletion, substitution or swap is allowed. */
private fun oneEditApart(title: String, start: Int, end: Int, query: String): Boolean {
    val length = end - start
    val difference = length - query.length
    if (difference !in -1..1) return false
    var i = 0
    while (i < length && i < query.length && title[start + i] == query[i]) i++
    if (i == length || i == query.length) return true
    val remaining = query.length - i
    return when (difference) {
        -1 -> query.regionMatches(i + 1, title, start + i, remaining - 1)
        1 -> query.regionMatches(i, title, start + i + 1, remaining)
        else -> query.regionMatches(i + 1, title, start + i + 1, remaining - 1) ||
            (remaining >= 2 && query[i] == title[start + i + 1] && query[i + 1] == title[start + i] &&
                query.regionMatches(i + 2, title, start + i + 2, remaining - 2))
    }
}
