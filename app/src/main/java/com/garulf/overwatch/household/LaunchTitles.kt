package com.garulf.overwatch.household

import com.garulf.overwatch.data.PlexTitleRow
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.profile.ProfileId

class LaunchTitles(
    private val appLabel: (String) -> String?,
    private val plexTitle: suspend (String) -> String?,
    private val steamName: suspend (ProfileId, Int) -> String?,
    private val videoTitle: suspend (String) -> String?,
) {
    suspend fun of(profile: ProfileId, itemKey: String): String? {
        val kind = itemKey.substringBefore(':', missingDelimiterValue = "")
        val id = itemKey.substringAfter(':', missingDelimiterValue = "")
        return when (kind) {
            "app" -> appLabel(id)
            "plex" -> plexTitle(id)
            "steam" -> id.toIntOrNull()?.let { steamName(profile, it) }
            "youtube" -> videoTitle(id)
            else -> null
        }
    }
}

fun PlexTitleRow.launchTitle(): String =
    if (kind == PlexKind.EPISODE) grandparentTitle ?: title else title
