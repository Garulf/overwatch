package com.garulf.overwatch.search

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.normalizeTitle
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.itemKey
import com.garulf.overwatch.plex.play.episodeNumbers
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.itemKey

enum class SearchKind { APP, MOVIE, SHOW, EPISODE, GAME, VIDEO }

sealed interface SearchResult {
    data class App(val app: LaunchableApp) : SearchResult
    data class Media(val item: PlexItem) : SearchResult
    data class Game(val entry: GameEntry) : SearchResult
    data class Video(val video: YouTubeVideo) : SearchResult
}

val SearchResult.key: String
    get() = when (this) {
        is SearchResult.App -> app.itemKey
        is SearchResult.Media -> item.itemKey
        is SearchResult.Game -> entry.key
        is SearchResult.Video -> video.itemKey
    }

internal val SearchResult.title: String
    get() = when (this) {
        is SearchResult.App -> app.label
        is SearchResult.Media -> item.title
        is SearchResult.Game -> entry.title
        is SearchResult.Video -> video.title
    }

internal val SearchResult.kind: SearchKind
    get() = when (this) {
        is SearchResult.App -> SearchKind.APP
        is SearchResult.Media -> when (item.kind) {
            PlexKind.MOVIE -> SearchKind.MOVIE
            PlexKind.EPISODE -> SearchKind.EPISODE
            else -> SearchKind.SHOW
        }
        is SearchResult.Game -> SearchKind.GAME
        is SearchResult.Video -> SearchKind.VIDEO
    }

private enum class MatchTier { EXACT, TITLE_PREFIX, WORD_PREFIX, SUBSTRING, ALIAS, TYPO }

private const val DAY_MS = 86_400_000L
private val CAMEL_CASE = Regex("(?<=\\p{Ll})(?=\\p{Lu})")

private fun SearchResult.aliases(title: String): List<String> = buildSet<String> {
    val words = this@aliases.title.replace(CAMEL_CASE, " ")
    val spaced = if (words == this@aliases.title) title else normalizeTitle(words)
    add(spaced)
    add(title.replace(" ", ""))
    val name = spaced.removePrefix("the ")
    val initials = name.filterIndexed { i, _ -> i == 0 || name[i - 1] == ' ' }
    if (initials.length in 2..8) add(initials)
    when (val result = this@aliases) {
        is SearchResult.App -> {
            val packageLabel = result.app.packageName.substringAfterLast('.')
            if (packageLabel.length >= 3) add(normalizeTitle(packageLabel))
        }
        is SearchResult.Game -> result.entry.hostApp?.let { add(normalizeTitle(it.title)) }
        is SearchResult.Video -> result.video.channelTitle?.let { add(normalizeTitle(it)) }
        is SearchResult.Media -> {
            val item = result.item
            item.titleSort?.let { add(normalizeTitle(it)) }
            if (item.kind == PlexKind.EPISODE) {
                val show = normalizeTitle(item.grandparentTitle.orEmpty())
                val number = episodeNumbers(item).joinToString("").lowercase()
                add("$show $title".trim())
                add("$show $number".trim())
                add(number)
            }
        }
    }
    remove(title)
    remove("")
}.toList()

private class Candidate(val result: SearchResult) {
    val key = result.key
    val title = normalizeTitle(result.title)
    val aliases = result.aliases(title)
    val lastPlayed = when (result) {
        is SearchResult.Game -> result.entry.steam?.lastPlayedAt
        is SearchResult.Media -> result.item.lastViewedAt
        else -> null
    } ?: 0L

    fun tier(query: String, wordPrefix: String): MatchTier? = when {
        title == query -> MatchTier.EXACT
        title.startsWith(query) -> MatchTier.TITLE_PREFIX
        title.contains(wordPrefix) -> MatchTier.WORD_PREFIX
        title.contains(query) -> MatchTier.SUBSTRING
        query.length >= 2 && aliases.any { it.startsWith(query) || it.contains(wordPrefix) } -> MatchTier.ALIAS
        query.length in 4..32 && matchesTypo(title, query) -> MatchTier.TYPO
        else -> null
    }
}

private class Match(val candidate: Candidate, val tier: MatchTier, stat: LaunchStat?, now: Long) {
    val lastUsed = maxOf(candidate.lastPlayed, stat?.lastLaunchedAt ?: 0L)
    private val count = maxOf(stat?.launchCount ?: 0, (candidate.result as? SearchResult.Media)?.item?.viewCount ?: 0)
    val usage = count.coerceIn(0, 8) + when {
        lastUsed <= 0 -> 0
        now - lastUsed <= DAY_MS -> 12
        now - lastUsed <= 7 * DAY_MS -> 8
        now - lastUsed <= 30 * DAY_MS -> 4
        else -> 1
    }
}

private val bestFirst = compareBy<Match> { it.tier }
    .thenByDescending { it.usage }
    .thenByDescending { it.lastUsed }
    .thenBy { it.candidate.title }
    .thenBy { it.candidate.result.kind }
    .thenBy { it.candidate.key }

internal class SearchIndex private constructor(private val candidates: List<Candidate>) {
    companion object {
        fun apps(items: List<LaunchableApp>) = SearchIndex(items.map { Candidate(SearchResult.App(it)) })
        fun media(items: List<PlexItem>) = SearchIndex(items.mapNotNull {
            if (it.kind == PlexKind.SEASON) null else Candidate(SearchResult.Media(it))
        })
        fun games(items: List<GameEntry>) = SearchIndex(items.map { Candidate(SearchResult.Game(it)) })
        fun videos(items: List<YouTubeVideo>) = SearchIndex(items.map { Candidate(SearchResult.Video(it)) })

        fun merge(vararg sources: SearchIndex) = SearchIndex(
            sources.flatMap { it.candidates }.distinctBy { it.key },
        )
    }

    fun search(
        query: String,
        stats: Map<String, LaunchStat> = emptyMap(),
        now: Long = System.currentTimeMillis(),
    ): List<SearchResult> {
        val needle = normalizeTitle(query)
        if (needle.isEmpty()) return emptyList()
        val wordPrefix = " $needle"
        return candidates.mapNotNull { candidate ->
            candidate.tier(needle, wordPrefix)?.let { Match(candidate, it, stats[candidate.key], now) }
        }.sortedWith(bestFirst).map { it.candidate.result }
    }
}
