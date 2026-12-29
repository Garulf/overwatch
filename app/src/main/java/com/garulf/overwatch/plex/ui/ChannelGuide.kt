package com.garulf.overwatch.plex.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.garulf.overwatch.plex.PlexBrowser
import com.garulf.overwatch.plex.PlexCollection
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.plex.player.COMMERCIALS
import com.garulf.overwatch.plex.player.channelIntent
import com.garulf.overwatch.plex.player.commercials
import com.garulf.overwatch.plex.player.lineup
import com.garulf.overwatch.plex.player.playbackPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal const val HOLIDAY_CHANNEL = "Hallmark Holiday"

/** The channels a library can play, made from its collections, and what happens when one is tuned in. */
internal class ChannelGuide(
    private val browser: PlexBrowser,
    private val viewer: PlexViewer,
    private val scope: CoroutineScope,
    private val context: Context,
) {
    private val preferences = context.playbackPreferences()
    private var collections by mutableStateOf<List<PlexCollection>?>(null)
    private var message by mutableStateOf<String?>(null)
    private var tuning by mutableStateOf(false)
    private var ads by mutableStateOf(preferences.getBoolean(COMMERCIALS, false))

    val movies = browser.kind == PlexKind.MOVIE
    val spots get() = collections.orEmpty().commercials()?.takeIf { movies }
    val holidays get() = collections.orEmpty().firstOrNull { it.title.equals(HOLIDAY_CHANNEL, true) && movies }
    val channels get() = collections.orEmpty().filter { it != spots && it != holidays }
    val adsOn get() = ads && spots != null

    /** What went wrong or is happening now, or null when the channels are just waiting to be picked. */
    val note: String?
        get() = when {
            tuning -> "Tuning in…"
            message != null -> message
            collections == null -> "Loading channels…"
            else -> null
        }

    suspend fun load() {
        collections = browser.collections(viewer)
        if (collections == null) message = "Couldn’t load channels. Reopen Channels to retry."
    }

    fun playCommercials(on: Boolean) {
        ads = on
        preferences.edit().putBoolean(COMMERCIALS, on).apply()
    }

    fun tuneHolidays() {
        val channel = holidays
        if (channel != null) tune(channel) { emptyList() }
        else message = "Add your holiday movies to Hallmark Holiday in Plex, then reopen Channels."
    }

    fun shuffle(library: List<PlexItem>) = tune(null) { library }

    fun tune(channel: PlexCollection) = tune(channel) { emptyList() }

    private fun tune(channel: PlexCollection?, library: () -> List<PlexItem>) {
        if (tuning || collections == null) return
        tuning = true
        scope.launch {
            try {
                val titles = if (channel == null) library() else browser.contents(viewer, channel.key).orEmpty()
                val lineup = browser.lineup(viewer, titles, spots, ads)
                if (lineup == null) {
                    message = "Couldn’t load the Commercials collection."
                    return@launch
                }
                if (lineup.programs.isEmpty()) {
                    message = "No playable titles here. Check this collection in Plex."
                    return@launch
                }
                message = null
                context.startActivity(context.channelIntent(lineup, viewer, series = !movies))
            } finally {
                tuning = false
            }
        }
    }
}

@Composable
internal fun rememberChannelGuide(browser: PlexBrowser, viewer: PlexViewer): ChannelGuide {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val guide = remember(browser, viewer, context) { ChannelGuide(browser, viewer, scope, context) }
    LaunchedEffect(guide) { guide.load() }
    return guide
}
