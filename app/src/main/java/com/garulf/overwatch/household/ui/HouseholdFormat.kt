package com.garulf.overwatch.household.ui

import com.garulf.overwatch.household.HouseholdActivity
import com.garulf.overwatch.household.HouseholdCard
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexSession
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.ui.relativeTimeInSentence
import java.time.Instant
import java.time.ZoneId

const val HOUSEHOLD_TITLE = "Household"
const val HOUSEHOLD_SUBTITLE = "Who is watching or playing right now"
const val HOUSEHOLD_NOTE =
    "Activity comes from Plex sessions, Steam's in-game status and launches on this TV. Nothing here signs anyone in or out of another app."
const val HOUSEHOLD_PARTIAL = "Some activity couldn't be loaded."
const val HOUSEHOLD_ALONE = "Add people in Settings > Profiles."

private const val MS_PER_MINUTE = 60_000L
private const val SEPARATOR = " \u00b7 "

enum class HouseholdPresence { LIVE, ONLINE, OFFLINE }

data class HouseholdRow(
    val key: String,
    val profile: Profile,
    val you: Boolean,
    val tag: String?,
    val status: String,
    val presence: HouseholdPresence,
    val line: String,
    val sub: String?,
    val art: Any?,
    val progress: Float?,
)

fun householdKey(profile: Profile) = "household:${profile.id.value}"

fun householdRow(card: HouseholdCard, owner: Boolean, now: Instant, zone: ZoneId): HouseholdRow {
    val profile = card.profile
    val tag = when {
        card.you -> "You"
        owner -> "Owner"
        else -> null
    }
    val base = HouseholdRow(householdKey(profile), profile, card.you, tag, "Nothing yet", HouseholdPresence.OFFLINE, "", null, null, null)
    return when (val activity = card.activity) {
        null -> base
        is HouseholdActivity.Watching -> watching(base, activity.session)
        is HouseholdActivity.Playing -> base.copy(
            status = "Playing now \u00b7 Steam",
            presence = HouseholdPresence.LIVE,
            line = "${profile.name} is playing ${activity.presence.game.orEmpty()}",
            art = activity.presence.appId?.let { SteamArt(it, SteamArtKind.HEADER) },
        )
        is HouseholdActivity.LastHere -> {
            val launch = activity.launch
            base.copy(
                status = "Last seen \u00b7 ${relativeTimeInSentence(Instant.ofEpochMilli(launch.at), now, zone)}",
                line = launch.title?.let { "${profile.name} opened $it" } ?: "${profile.name} used Overwatch",
            )
        }
    }
}

private fun watching(base: HouseholdRow, session: PlexSession): HouseholdRow {
    val verb = if (session.paused) "Paused" else "Watching now"
    val status = session.player?.let { "$verb$SEPARATOR$it" } ?: verb
    val remaining = remainingMs(session)
    val parts = listOfNotNull(
        session.season?.let { "S$it" },
        session.episode?.let { "E$it" },
        remaining?.let { "${minutesLeft(it)} min left" },
    )
    return base.copy(
        status = status,
        presence = if (session.paused) HouseholdPresence.ONLINE else HouseholdPresence.LIVE,
        line = "${base.profile.name} is watching ${session.title}",
        sub = parts.takeIf { it.isNotEmpty() }?.joinToString(SEPARATOR),
        art = session.artPath?.let { PlexArt(it, PlexArtSizes.WIDE) },
        progress = progressOf(session),
    )
}

private fun remainingMs(session: PlexSession): Long? {
    val offset = session.viewOffsetMs ?: return null
    val duration = session.durationMs ?: return null
    return (duration - offset).coerceAtLeast(0)
}

private fun minutesLeft(remainingMs: Long): Long = (remainingMs + MS_PER_MINUTE - 1) / MS_PER_MINUTE

private fun progressOf(session: PlexSession): Float? {
    val offset = session.viewOffsetMs ?: return null
    val duration = session.durationMs?.takeIf { it > 0 } ?: return null
    return (offset.toFloat() / duration).coerceIn(0f, 1f)
}
