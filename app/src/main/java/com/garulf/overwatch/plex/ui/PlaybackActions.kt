package com.garulf.overwatch.plex.ui

import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexLibrary
import com.garulf.overwatch.plex.play.HandoffResult
import com.garulf.overwatch.plex.play.PlayAction
import com.garulf.overwatch.plex.play.PlayDefaultStore
import com.garulf.overwatch.plex.play.PlayOption
import com.garulf.overwatch.plex.play.PlexHandoff
import com.garulf.overwatch.plex.play.defaultKey
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.flow.first

const val PLEX_NOT_INSTALLED_MESSAGE = "Plex isn't installed on this TV."
const val PLEX_UNREACHABLE_MESSAGE = "Couldn't reach your Plex server."
const val NOTHING_TO_SHUFFLE_MESSAGE = "No episodes to shuffle yet."

/** Play, pick and row actions shared by the details page and the show page. Each returns a message to show, or null. */
class PlaybackActions(
    private val library: PlexLibrary,
    private val defaults: PlayDefaultStore,
    private val handoff: PlexHandoff,
    private val profile: ProfileId,
) {
    suspend fun play(item: PlexItem, option: PlayOption): String? = messageFor(handoff.open(item, option, profile))

    /** [episodes] is null when they couldn't be loaded. */
    suspend fun shuffle(show: PlexItem, episodes: List<PlexItem>?): String? = when {
        episodes == null -> PLEX_UNREACHABLE_MESSAGE
        episodes.isEmpty() -> NOTHING_TO_SHUFFLE_MESSAGE
        else -> messageFor(handoff.shuffle(show, episodes, profile))
    }

    private fun messageFor(result: HandoffResult): String? = when (result) {
        HandoffResult.Started -> null
        HandoffResult.NotInstalled -> PLEX_NOT_INSTALLED_MESSAGE
        HandoffResult.BuiltInUnavailable -> "Couldn't open the built-in player."
        HandoffResult.NoServer -> PLEX_UNREACHABLE_MESSAGE
    }

    suspend fun pick(item: PlexItem, option: PlayOption): String? {
        if (!handoff.builtIn.first()) defaults.set(profile.value, defaultKey(item), option)
        return play(item, option)
    }

    suspend fun runAction(item: PlexItem, action: PlayAction): String? = when (action) {
        PlayAction.MARK_WATCHED -> setWatched(item, true)
        PlayAction.MARK_UNWATCHED -> setWatched(item, false)
        PlayAction.AUDIO_SUBTITLES, PlayAction.GO_TO_SHOW -> null
    }

    private suspend fun setWatched(item: PlexItem, watched: Boolean): String? =
        if (library.setWatched(item, watched, profile)) null else PLEX_UNREACHABLE_MESSAGE
}
