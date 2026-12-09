package com.garulf.overwatch.plex.play

import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind

enum class PlexLinkForm(val caps: LinkCapabilities) {
    LIBRARIES_UNMATCHED(LinkCapabilities(autoplay = false, startAt = false)),
    PREPLAY(LinkCapabilities(autoplay = false, startAt = false)),
    PLAY(LinkCapabilities(autoplay = true, startAt = false)),
    WEB_DETAILS(LinkCapabilities(autoplay = false, startAt = false)),
}

val ACTIVE_LINK_FORM = PlexLinkForm.LIBRARIES_UNMATCHED

private fun metadataKey(ratingKey: String) = "%2Flibrary%2Fmetadata%2F$ratingKey"

private fun showRatingKey(item: PlexItem): String = when (item.kind) {
    PlexKind.EPISODE -> item.grandparentRatingKey ?: item.ratingKey
    PlexKind.SEASON -> item.parentRatingKey ?: item.ratingKey
    else -> item.ratingKey
}

/** No form carries a start position yet, so [option] does not change the URI until one does. */
@Suppress("UNUSED_PARAMETER")
fun plexLinkUri(form: PlexLinkForm, machineId: String, item: PlexItem, option: PlayOption): String {
    val key = metadataKey(item.ratingKey)
    return when (form) {
        PlexLinkForm.LIBRARIES_UNMATCHED ->
            if (item.kind == PlexKind.MOVIE) {
                "plex://libraries/$machineId/unmatched/$key"
            } else {
                "plex://libraries/$machineId/unmatched/tv/${metadataKey(showRatingKey(item))}"
            }
        PlexLinkForm.PREPLAY -> "plex://preplay/?metadataKey=$key&server=$machineId"
        PlexLinkForm.PLAY -> "plex://play/?metadataKey=$key&server=$machineId"
        PlexLinkForm.WEB_DETAILS -> "https://app.plex.tv/desktop#!/server/$machineId/details?key=$key"
    }
}
