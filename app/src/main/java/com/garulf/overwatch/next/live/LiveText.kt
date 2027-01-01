package com.garulf.overwatch.next.live

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.garulf.overwatch.plex.live.LiveView
import com.garulf.overwatch.plex.live.Programme
import com.garulf.overwatch.plex.live.player.ALL_CHANNELS
import com.garulf.overwatch.plex.live.player.FAVORITE_CHANNELS
import java.util.Date

internal const val NO_SCHEDULE = "No schedule"
internal const val LOADING_SCHEDULE = "Loading…"

/** Writes a time of day the way this TV is set to. */
@Composable
internal fun rememberClockTime(): (Long) -> String {
    val context = LocalContext.current
    val format = remember(context) { DateFormat.getTimeFormat(context) }
    return remember(format) { { ms -> format.format(Date(ms)) } }
}

internal fun Programme.times(clockTime: (Long) -> String): String = "${clockTime(startMs)} to ${clockTime(endMs)}"

/** The show's name when there is one, because an episode's own title says little in a guide. */
internal val Programme.heading: String get() = show ?: title
internal val Programme.detail: String? get() = title.takeIf { show != null && it != show }

internal val LiveView.title: String
    get() = when (this) {
        LiveView.OnNow -> "On now"
        LiveView.Guide -> "Guide"
        LiveView.Favorites -> FAVORITE_CHANNELS
        is LiveView.InCategory -> category.title
    }

/** What the channels of a view are called once one of them plays. */
internal val LiveView.listTitle: String
    get() = when (this) {
        LiveView.Guide, LiveView.OnNow -> ALL_CHANNELS
        LiveView.Favorites, is LiveView.InCategory -> title
    }

internal fun emptyText(view: LiveView): String =
    if (view == LiveView.Favorites) "No favorites yet. Hold OK on a channel to add it." else "No channels here."
