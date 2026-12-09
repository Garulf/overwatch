package com.garulf.overwatch.search

import com.garulf.overwatch.apps.LaunchableApp
import java.text.Normalizer

enum class SearchKind { APP }

data class SearchHit(val key: String, val title: String, val kind: SearchKind)

private val DIACRITICS = Regex("\\p{Mn}+")
private val SPACES = Regex("\\s+")

private fun normalize(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(DIACRITICS, "")
        .lowercase()
        .replace(SPACES, " ")
        .trim()

private enum class MatchTier { TITLE_PREFIX, WORD_PREFIX, SUBSTRING }

private fun tierOf(title: String, query: String): MatchTier? = when {
    title.startsWith(query) -> MatchTier.TITLE_PREFIX
    title.split(' ').any { it.startsWith(query) } -> MatchTier.WORD_PREFIX
    title.contains(query) -> MatchTier.SUBSTRING
    else -> null
}

fun rankApps(query: String, apps: List<LaunchableApp>): List<SearchHit> {
    val needle = normalize(query)
    if (needle.isEmpty()) return emptyList()
    return apps
        .mapNotNull { app ->
            val title = normalize(app.label)
            tierOf(title, needle)?.let { tier -> Triple(tier, title, app) }
        }
        .sortedWith(compareBy({ it.first }, { it.second }))
        .map { (_, _, app) -> SearchHit(app.packageName, app.label, SearchKind.APP) }
}
