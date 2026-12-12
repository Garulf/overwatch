package com.garulf.overwatch.games

import com.garulf.overwatch.steam.SteamStoreInfo
import com.garulf.overwatch.steam.SteamTagWeight
import kotlin.math.sqrt

const val SIMILAR_GAMES_CAP = 12
const val SAME_DEVELOPER_MIN = 2
private const val MIN_SCORE = 0.35
private const val FRANCHISE_BONUS = 0.3
private const val DEVELOPER_BONUS = 0.2

/** Cosine similarity of two games' store tag weights: 1 for the same tag mix, 0 for no tag in common. */
fun tagCosine(a: List<SteamTagWeight>, b: List<SteamTagWeight>): Double {
    val weightsB = b.associate { it.tagId to it.weight.toDouble() }
    val dot = a.sumOf { tag -> tag.weight * (weightsB[tag.tagId] ?: 0.0) }
    val norms = norm(a) * norm(b)
    return if (norms == 0.0) 0.0 else dot / norms
}

private fun norm(tags: List<SteamTagWeight>) = sqrt(tags.sumOf { it.weight.toDouble() * it.weight })

fun gameSimilarity(a: SteamStoreInfo, b: SteamStoreInfo): Double {
    val franchise = if (a.franchises.any { it in b.franchises }) FRANCHISE_BONUS else 0.0
    val developer = if (a.developers.any { it in b.developers }) DEVELOPER_BONUS else 0.0
    return tagCosine(a.tags, b.tags) + franchise + developer
}

/** Owned Steam games most like [game], less played first among equals so forgotten games resurface. */
fun similarGames(game: GameEntry, info: SteamStoreInfo, library: List<GameEntry>, infos: Map<Int, SteamStoreInfo>): List<GameEntry> =
    library.asSequence()
        .filter { it.key != game.key && it.steam != null }
        .mapNotNull { other -> infos[other.steam!!.appId]?.let { other to gameSimilarity(info, it) } }
        .filter { (_, score) -> score >= MIN_SCORE }
        .sortedWith(compareByDescending<Pair<GameEntry, Double>> { it.second }.thenBy { it.first.steam!!.playtimeForeverMin })
        .take(SIMILAR_GAMES_CAP)
        .map { it.first }
        .toList()

/**
 * Other owned games by [game]'s first developer that [shown] does not already list, most played first,
 * or nothing when fewer than [SAME_DEVELOPER_MIN].
 */
fun gamesBySameDeveloper(
    game: GameEntry,
    info: SteamStoreInfo,
    library: List<GameEntry>,
    infos: Map<Int, SteamStoreInfo>,
    shown: List<GameEntry> = emptyList(),
): List<GameEntry> {
    val developer = info.developers.firstOrNull() ?: return emptyList()
    val shownKeys = shown.mapTo(HashSet()) { it.key }
    val others = library
        .filter { other ->
            other.key != game.key && other.key !in shownKeys &&
                other.steam?.let { infos[it.appId] }?.developers?.contains(developer) == true
        }
        .sortedByDescending { it.steam?.playtimeForeverMin ?: 0 }
        .take(SIMILAR_GAMES_CAP)
    return if (others.size >= SAME_DEVELOPER_MIN) others else emptyList()
}
