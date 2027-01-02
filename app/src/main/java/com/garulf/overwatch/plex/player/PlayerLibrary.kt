package com.garulf.overwatch.plex.player

import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexLibrary
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.RelatedRow
import com.garulf.overwatch.plex.ui.fallbackSeason
import com.garulf.overwatch.plex.ui.nextUp
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow

/** What the library adds to a playing title: the [show] an episode belongs to, and titles like it. */
internal data class TitleExtras(val show: PlexRichDetail? = null, val related: List<RelatedRow> = emptyList())

/** What a player can ask the library about other titles, and have played from it. */
internal interface PlayerLibrary {
    /** False while the order of titles is fixed, as it is in a channel. */
    val queues: Boolean

    fun extras(item: PlexItem): Flow<TitleExtras>

    /** Returns false when [item] has nothing to play. */
    suspend fun play(item: PlexItem): Boolean

    /** Returns false when [item] has nothing to play. */
    suspend fun playNext(item: PlexItem): Boolean
}

internal suspend fun PlexLibrary.richOf(ratingKey: String, profile: ProfileId): PlexRichDetail? =
    cachedRich(ratingKey, profile) ?: (refreshItem(ratingKey, profile) as? ItemRefresh.Ok)?.detail?.rich

/** The related titles can take seconds, so what is known about the show doesn't wait for them. */
internal fun PlexLibrary.extrasFor(item: PlexItem, profile: ProfileId): Flow<TitleExtras> = flow {
    val showKey = item.grandparentRatingKey.takeIf { item.kind == PlexKind.EPISODE }
    if (item.kind == PlexKind.EPISODE && showKey == null) return@flow
    val about = TitleExtras(show = showKey?.let { richOf(it, profile) })
    emit(about)
    emit(about.copy(related = related(showKey ?: item.ratingKey, profile)))
}

/** [item] itself, or the episode a show goes on with. */
internal suspend fun PlexLibrary.playable(item: PlexItem, profile: ProfileId): PlexItem? = when (item.kind) {
    PlexKind.MOVIE, PlexKind.EPISODE -> item
    PlexKind.SEASON -> null
    PlexKind.SHOW -> {
        val onDeck = (refreshItem(item.ratingKey, profile, includeOnDeck = true) as? ItemRefresh.Ok)?.detail?.onDeck
        onDeck ?: fallbackSeason(childrenOf(item, profile))?.let { nextUp(item.ratingKey, null, emptyList(), childrenOf(it, profile)) }
    }
}

private suspend fun PlexLibrary.childrenOf(item: PlexItem, profile: ProfileId): List<PlexItem> {
    refreshChildren(item.ratingKey, profile)
    return children(item.ratingKey, profile).first().orEmpty()
}
