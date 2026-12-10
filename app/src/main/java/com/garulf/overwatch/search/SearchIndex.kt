package com.garulf.overwatch.search

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.itemKey
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.itemKey
import java.text.Normalizer

enum class SearchKind { APP, MOVIE, SHOW, GAME, VIDEO }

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

fun appHitKey(app: LaunchableApp) = "app:${app.packageName}"

private class Candidate(val title: String, val hit: SearchHit)

private fun searchKindOf(item: PlexItem): SearchKind? = when (item.kind) {
    PlexKind.MOVIE -> SearchKind.MOVIE
    PlexKind.SHOW -> SearchKind.SHOW
    else -> null
}

fun rankAll(
    query: String,
    apps: List<LaunchableApp>,
    plex: List<PlexItem>,
    games: List<GameEntry> = emptyList(),
    videos: List<YouTubeVideo> = emptyList(),
): List<SearchHit> {
    val needle = normalize(query)
    if (needle.isEmpty()) return emptyList()
    val candidates = apps.map { Candidate(it.label, SearchHit(appHitKey(it), it.label, SearchKind.APP)) } +
        plex.mapNotNull { item ->
            searchKindOf(item)?.let { Candidate(item.title, SearchHit(item.itemKey, item.title, it)) }
        } +
        games.map { Candidate(it.title, SearchHit(it.key, it.title, SearchKind.GAME)) } +
        videos.map { Candidate(it.title, SearchHit(it.itemKey, it.title, SearchKind.VIDEO)) }
    return candidates
        .mapNotNull { candidate ->
            val title = normalize(candidate.title)
            tierOf(title, needle)?.let { tier -> Triple(tier, title, candidate.hit) }
        }
        .sortedWith(compareBy({ it.first }, { it.second }, { it.third.kind }))
        .map { it.third }
}
