package com.garulf.overwatch.home.band

import androidx.compose.runtime.compositionLocalOf
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.forDisplay
import com.garulf.overwatch.plex.play.formatStatDuration
import com.garulf.overwatch.plex.ui.ClientOrder
import com.garulf.overwatch.plex.ui.PlayFilter
import com.garulf.overwatch.plex.ui.filteredLibrary
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.watchlater.WatchAction
import com.garulf.overwatch.watchlater.watchKey
import com.garulf.overwatch.youtube.parseChannelId
import kotlinx.serialization.Serializable

@Serializable
data class MovieView(
    val libraryId: String,
    val section: String?,
    val filter: String,
    val order: String,
    val minutes: Int,
    val title: String,
) {
    fun select(items: List<PlexItem>): List<PlexItem> {
        val watched = PlayFilter.entries.find { it.name == filter } ?: return emptyList()
        val sort = ClientOrder.entries.find { it.name == order } ?: return emptyList()
        return filteredLibrary(items, section, watched, sort, minutes)
    }
}

internal fun HomeRows.heading(row: BandRowKind) =
    if (row == BandRowKind.SAVED_VIEW) layout.movies?.title ?: row.heading else row.heading

internal class HomeEditor(val layout: PersonalLayout, val update: ((HomeRows) -> HomeRows) -> Unit) {
    fun shortcut(key: String, title: String): WatchAction {
        val remove = key in layout.shortcuts
        return WatchAction(if (remove) "Remove from Shortcuts" else "Add to Shortcuts") {
            update { rows ->
                val pins = rows.layout.shortcuts
                val next = if (remove) pins - key else pins + (key to title.take(200))
                val base = if (remove) rows else rows.add(BandRowKind.SHORTCUTS)
                base.copy(layout = rows.layout.copy(shortcuts = next))
            }
        }
    }

    fun save(view: MovieView) {
        update { it.add(BandRowKind.SAVED_VIEW).copy(layout = it.layout.copy(movies = view)) }
    }
}

internal val LocalHomeEditor = compositionLocalOf<HomeEditor?> { null }

data class LibraryAccess(val id: String? = null, val youtube: Boolean = false)

internal fun shortcutCards(
    pins: Map<String, String>,
    apps: List<LaunchableApp>,
    games: List<GameEntry>,
    shows: List<PlexItem>,
    access: LibraryAccess,
): List<BandCard> {
    if (pins.isEmpty()) return emptyList()
    val availableApps = apps.associateBy { it.itemKey }
    val availableGames = games.associateBy { it.key }
    val availableShows = shows.associateBy { it.watchKey(access.id) }
    return pins.mapNotNull { (key, label) ->
        val app = availableApps[key]
        val game = availableGames[key]
        val show = availableShows[key]
        val channel = if (access.youtube && key.startsWith("channel/")) parseChannelId(key.substringAfter('/')) else null
        when {
            app != null -> BandCard(key, "", app.label, "APP", BandArt.Plex(null), BandTarget.App(app), "", null)
            game != null -> BandCard(key, "", game.title, "GAME", game.artAppId?.let { BandArt.Steam(it) } ?: BandArt.Plex(null),
                BandTarget.Open(Page.Game(game.key)), "", null)
            show != null -> newPlexCard(show, "").copy(category = "TV SHOW", subtitle = "")
            channel != null -> BandCard(key, "", label, "YOUTUBE CHANNEL", BandArt.Plex(null), BandTarget.Channel(channel.value), "", null)
            else -> null
        }?.copy(shortcut = key)
    }
}

internal fun HomeRows.extraCards(
    access: LibraryAccess,
    movies: List<PlexItem>,
    continuing: List<PlexItem>,
    games: List<GameEntry>,
    shortcuts: List<BandCard>,
    now: Long,
    year: Int,
): Map<BandRowKind, List<BandCard>> = buildMap {
    fun active(kind: BandRowKind) = kind in order && kind !in hidden
    put(BandRowKind.SHORTCUTS, shortcuts)
    if (active(BandRowKind.REDISCOVER)) {
        put(BandRowKind.REDISCOVER, games.filter { (it.steam?.lastPlayedAt ?: 0L) in 1L..(now - 180L * 86_400_000) }
            .sortedByDescending { it.steam?.playtimeForeverMin }.take(12).map { game ->
                BandCard(game.key, "", game.title, "LAST PLAYED OVER SIX MONTHS AGO",
                    game.artAppId?.let { BandArt.Steam(it) } ?: BandArt.Plex(null), BandTarget.Open(Page.Game(game.key)), "Steam", null)
            })
    }
    if (access.id == null) return@buildMap
    if (active(BandRowKind.SAVED_VIEW)) layout.movies?.takeIf { it.libraryId == access.id }?.let { view ->
        put(BandRowKind.SAVED_VIEW, view.select(movies).take(16).map {
            newPlexCard(it, formatStatDuration(it.durationMs).orEmpty()).copy(category = "MOVIE", subtitle = it.year?.toString().orEmpty())
        })
    }
    if (active(BandRowKind.FINISH)) {
        put(BandRowKind.FINISH, continuing.mapNotNull { item ->
            val left = (item.durationMs ?: return@mapNotNull null) - item.viewOffsetMs
            if (item.viewOffsetMs <= 0 || left !in 1L until 30 * 60_000L) return@mapNotNull null
            newPlexCard(item.forDisplay(layout.hideSpoilers), "").copy(category = "${formatStatDuration(left)} LEFT")
        }.take(12))
    }
    if (active(BandRowKind.RELEASES)) {
        put(BandRowKind.RELEASES, movies.filter { (it.year ?: 0) in year - 1..year }
            .sortedWith(compareByDescending<PlexItem> { it.year }.thenByDescending { it.addedAt }).take(12)
            .map { newPlexCard(it, "").copy(category = "RECENT RELEASE") })
    }
}
