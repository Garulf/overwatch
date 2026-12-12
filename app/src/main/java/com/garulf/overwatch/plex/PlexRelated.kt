package com.garulf.overwatch.plex

const val RELATED_COUNT = 12
const val MORE_LIKE_THIS = "More like this"
private const val OTHER_HUB_CAP = 2
private const val SIMILAR_SUFFIX = ".similar"

/** One hub of Plex's related hubs. [items] is empty when the server only sent [key] (`more` hubs). */
data class PlexHub(val identifier: String, val title: String, val key: String?, val items: List<PlexItem>)

/** A titled row of library items under a page's play row. */
data class RelatedRow(val title: String, val items: List<PlexItem>)

/** The hub identifier up to its first numeric segment: `movie.by.actor.or.director.1.252` -> `movie.by.actor.or.director`. */
fun hubPrefix(identifier: String): String =
    identifier.split('.').takeWhile { segment -> segment.isEmpty() || !segment.all(Char::isDigit) }.joinToString(".")

fun isSimilarHub(hub: PlexHub): Boolean = hubPrefix(hub.identifier).endsWith(SIMILAR_SUFFIX)

/** The hubs a page shows: the similar hub first as "More like this", then at most two others with the server's titles. */
fun pickRelatedHubs(hubs: List<PlexHub>): List<PlexHub> {
    val similar = hubs.firstOrNull(::isSimilarHub)
    val others = hubs.filterNot(::isSimilarHub).filter { it.title.isNotBlank() }.take(OTHER_HUB_CAP)
    return listOfNotNull(similar) + others
}

fun relatedRows(hubs: List<PlexHub>, ratingKey: String): List<RelatedRow> =
    hubs.mapNotNull { hub ->
        val items = hub.items.filter { it.ratingKey != ratingKey }.distinctBy { it.ratingKey }.take(RELATED_COUNT)
        val title = if (isSimilarHub(hub)) MORE_LIKE_THIS else hub.title
        RelatedRow(title, items).takeIf { items.isNotEmpty() }
    }
