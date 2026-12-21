package com.garulf.overwatch.web

import com.garulf.overwatch.AppContainer
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.play.*
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.gamestream.displayName
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.HandoffResult
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.search.SearchResult
import com.garulf.overwatch.search.searchEpisodes
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.stream.StreamClient
import com.garulf.overwatch.youtube.play.VideoLaunch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

internal fun AppContainer.phoneLibrary(profile: ProfileId, ready: () -> Boolean) = PhoneLibrary(
    titles = { shelf -> withContext(Dispatchers.IO) { titles(profile, shelf) } },
    children = { key ->
        withContext(Dispatchers.IO) {
            plexRepository.refreshChildren(key, profile)
            plexRepository.children(key, profile).first().orEmpty().map { SearchResult.Media(it) }
        }
    },
    thumbnail = { item -> phoneThumbnail(item) },
    play = { result ->
        if (!ready()) false else when (result) {
            is SearchResult.App -> appLauncher.launch(result.app, profile) == LaunchResult.Started
            is SearchResult.Media -> plexHandoff.resumeFromHome(result.item, profile) == HandoffResult.Started
            is SearchResult.Video -> videoLauncher.play(result.video, profile) == VideoLaunch.Started
            is SearchResult.Game -> streamGame(result.entry, profile, ready)
        }
    },
)

private suspend fun AppContainer.titles(profile: ProfileId, shelf: Shelf): List<SearchResult> = when (shelf) {
    Shelf.APP, Shelf.GAME -> {
        val hidden = database.appPrefDao().observe(profile.value).first().filter { it.hidden }.mapTo(hashSetOf()) { it.packageName }
        val apps = appRepository.apps.value.orEmpty().filterNot { it.packageName in hidden }
        if (shelf == Shelf.APP) apps.map { SearchResult.App(it) }
        else apps.filter { it.isGame }.map { SearchResult.App(it) } +
            gameLibrary.games(profile).first().orEmpty().map { SearchResult.Game(it) }
    }
    Shelf.MOVIE, Shelf.SHOW -> {
        val kind = if (shelf == Shelf.MOVIE) PlexKind.MOVIE else PlexKind.SHOW
        val library = plexRepository.library(kind, profile)
        val items = library.first() ?: run {
            plexRepository.refreshLibraries(profile)
            library.first().orEmpty()
        }
        items.sortedByDescending { it.addedAt }.map { SearchResult.Media(it) }
    }
    Shelf.EPISODE -> searchEpisodes(plexRepository, profile).first().map { SearchResult.Media(it) }
    Shelf.VIDEO -> youtubeRepository.videos(profile).first().orEmpty().map { SearchResult.Video(it) }
    Shelf.SEASON -> emptyList()
}

private suspend fun AppContainer.streamGame(entry: GameEntry, profile: ProfileId, ready: () -> Boolean): Boolean {
    val stored = gameDefaults.observe(profile.value, entry.key).first()
    val client = gameLauncher.streamClient.first()
    val host = gameHost.state.value
    val context = GameContext(
        hostName = gameHost.config.value?.displayName().orEmpty(),
        hostConfigured = gameHost.config.value != null,
        host = host,
        canWake = false,
        moonlightInstalled = packageCheck.installed(MOONLIGHT_PACKAGE),
        steamLinkInstalled = packageCheck.installed(STEAM_LINK_PACKAGE),
        streamInOverwatch = client == StreamClient.OVERWATCH,
    )
    val ui = gameButtonModel(entry, context, stored, waking = false).ui
    val option = ui.default?.takeIf { ui.enabled } ?: return false
    if (option == GameOption.MOONLIGHT && host !is HostState.Awake) return false
    return ready() && gameLauncher.launch(entry, option, profile, client) == GameLaunch.Started
}
