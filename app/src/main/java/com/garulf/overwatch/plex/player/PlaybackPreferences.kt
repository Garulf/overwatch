package com.garulf.overwatch.plex.player

import android.content.Context
import com.garulf.overwatch.plex.PlexMarker

internal const val SKIP_INTROS = "intro"
internal const val SKIP_CREDITS = "credits"
internal const val COMMERCIALS = "commercials"

internal fun Context.playbackPreferences() = getSharedPreferences("plex_playback", Context.MODE_PRIVATE)

internal class AutomaticSkips(private val enabled: (String) -> Boolean) {
    private val skipped = mutableSetOf<PlexMarker>()

    fun target(marker: PlexMarker?, playing: Boolean): Long? {
        if (!playing || marker == null || !enabled(marker.type) || !skipped.add(marker)) return null
        return marker.endMs
    }
}
