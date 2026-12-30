package com.garulf.overwatch.next.details

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import com.garulf.overwatch.home.ImageBackdrop
import com.garulf.overwatch.next.library.watchState
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.ui.episodeLabel
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexDetail
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.displayItem
import com.garulf.overwatch.plex.play.PlayAction
import com.garulf.overwatch.plex.play.PlayOption
import com.garulf.overwatch.plex.ui.DetailsUiState
import com.garulf.overwatch.plex.ui.DetailsViewModel
import com.garulf.overwatch.plex.ui.SeasonUiState
import com.garulf.overwatch.plex.ui.SeasonViewModel
import com.garulf.overwatch.plex.ui.ShowUiState
import com.garulf.overwatch.plex.ui.ShowViewModel
import com.garulf.overwatch.plex.ui.countedSeasons
import com.garulf.overwatch.plex.ui.parentShowPage
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.shell.Page

/** A film or an episode. */
@Composable
fun NextDetailsPage(
    viewModel: DetailsViewModel,
    imageLoader: ImageLoader,
    sceneLoader: NextSceneLoader,
    onOpenPage: (Page) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }
    var revealed by remember(state.item?.ratingKey) { mutableStateOf(false) }
    val shown = if (revealed) state.item else state.item?.displayItem()
    val hidden = shown !== state.item
    val open by rememberUpdatedState(onOpenPage)
    val show = shown?.parentShowPage()
    val commands = remember(viewModel, show) {
        DetailCommands(
            play = viewModel::play,
            pick = viewModel::pick,
            act = { if (it == PlayAction.GO_TO_SHOW) show?.let(open) else viewModel.runAction(it) },
            chooseStreams = viewModel::chooseStreams,
        )
    }
    val content = remember(state, shown, commands) {
        shown?.takeUnless { state.notFound }?.let { titleContent(state, it, hasShow = show != null, commands) }
    }
    val reveal = DetailAction("reveal", "Reveal episode details") { revealed = true }
    DetailScreen(
        content = if (hidden) content?.run { copy(pills = pills + reveal) } else content,
        message = state.message,
        imageLoader = imageLoader,
        sceneLoader = sceneLoader,
        onOpenPage = open,
    )
}

@Composable
fun NextShowPage(
    viewModel: ShowViewModel,
    imageLoader: ImageLoader,
    sceneLoader: NextSceneLoader,
    onOpenPage: (Page) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }
    val commands = remember(viewModel) { DetailCommands(viewModel::play, viewModel::pick, viewModel::runAction) }
    val content = remember(state, commands) {
        showContent(state, commands, shuffle = viewModel::shuffle, retry = { viewModel.refresh() })
    }
    DetailScreen(content, state.message, imageLoader, sceneLoader, onOpenPage)
}

@Composable
fun NextSeasonPage(
    viewModel: SeasonViewModel,
    imageLoader: ImageLoader,
    sceneLoader: NextSceneLoader,
    onOpenPage: (Page) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }
    val commands = remember(viewModel) { DetailCommands(viewModel::play, viewModel::pick, viewModel::runAction) }
    val content = remember(state, commands) { seasonContent(state, commands) }
    DetailScreen(content, state.message, imageLoader, sceneLoader, onOpenPage)
}

private fun plexLogo(path: String?) = path?.let { PlexArt(it, PlexArtSizes.LOGO) }

private fun plexScene(item: PlexItem) = widePath(item)?.let { ImageBackdrop(PlexArt(it, PlexArtSizes.HERO)) }

private fun watched(item: PlexItem) = listOfNotNull(watchState(item)?.label)

private fun titleContent(state: DetailsUiState, item: PlexItem, hasShow: Boolean, commands: DetailCommands): DetailContent {
    val streams = state.detail?.streams.orEmpty()
    val controls = state.model?.let { playControls(it, item.viewOffsetMs, streams, commands) } ?: PlayControls()
    val startsAt = if (state.model?.default == PlayOption.FROM_START) 0L else item.viewOffsetMs
    val goToShow = DetailAction(PlayAction.GO_TO_SHOW.name, "Go to show") { commands.act(PlayAction.GO_TO_SHOW) }
    return mediaContent(
        item, state.detail, state.rich,
        controls = PlayControls(controls.pills, controls.more + listOfNotNull(goToShow.takeIf { hasShow })),
        rows = state.sections.cardRows(),
        ready = state.model != null,
        showing = Showing(item.durationMs, startsAt),
    )
}

internal fun mediaContent(
    item: PlexItem,
    detail: PlexDetail?,
    rich: PlexRichDetail?,
    controls: PlayControls,
    rows: List<DetailCardRow>,
    ready: Boolean,
    showing: Showing,
) = DetailContent(
    title = item.grandparentTitle?.takeIf { item.kind == PlexKind.EPISODE } ?: item.title,
    logo = plexLogo(detail?.clearLogo),
    scene = plexScene(item),
    subtitle = item.episodeLabel,
    facts = titleFacts(item, detail, rich),
    asides = watched(item),
    plot = item.summary,
    genres = rich?.genres.orEmpty(),
    settled = detail != null,
    ready = ready,
    pills = controls.pills,
    more = controls.more,
    panel = mediaPanel(rich, detail?.streams.orEmpty()),
    rows = rows,
    showing = showing,
)

internal fun showContent(state: ShowUiState, commands: DetailCommands, shuffle: () -> Unit, retry: () -> Unit): DetailContent? {
    val show = state.show?.takeUnless { state.notFound } ?: return null
    val seasons = state.seasons.orEmpty()
    val controls = state.model?.let { playControls(it, resumeAtMs = null, streams = emptyList(), commands) } ?: PlayControls()
    val extra = when {
        seasons.isEmpty() -> DetailAction("retry", "Try again", run = retry).takeUnless { state.refreshing }
        state.model != null -> DetailAction("shuffle", if (state.shuffling) "Shuffling…" else "Shuffle", run = shuffle)
        else -> null
    }
    val seasonCount = countedSeasons(seasons).takeIf { it > 0 }?.let { counted(it, "season") }
    val episodeCount = show.leafCount?.takeIf { it > 0 }?.let { counted(it, "episode") }
    val facts = titleFacts(show, detail = null, state.rich)
    val year = facts.take(if (show.year == null) 0 else 1)
    return DetailContent(
        title = show.title,
        logo = plexLogo(state.clearLogo),
        scene = plexScene(show),
        subtitle = null,
        facts = year + listOfNotNull(seasonCount, episodeCount) + facts.drop(year.size),
        asides = watched(show),
        plot = show.summary,
        genres = state.rich?.genres.orEmpty(),
        settled = state.clearLogo != null || !state.refreshing,
        ready = state.model != null || !state.refreshing,
        pills = controls.pills + listOfNotNull(extra),
        more = controls.more,
        panel = showPanel(state.rich),
        rows = listOf(titleRow(SEASONS_ROW, "Seasons", seasons)).filter { it.entries.isNotEmpty() } + state.sections.cardRows(),
        startCards = listOfNotNull(state.currentSeason?.let { SEASONS_ROW to it }).toMap(),
    )
}

internal fun seasonContent(state: SeasonUiState, commands: DetailCommands): DetailContent? {
    val season = state.season?.takeUnless { state.notFound } ?: return null
    val episodes = state.episodes.orEmpty()
    val controls = state.model?.let { playControls(it, resumeAtMs = null, streams = emptyList(), commands) } ?: PlayControls()
    return DetailContent(
        title = season.parentTitle ?: season.title,
        logo = plexLogo(state.clearLogo),
        scene = plexScene(season),
        subtitle = seasonTitle(season),
        facts = listOfNotNull(season.year?.toString(), episodes.size.takeIf { it > 0 }?.let { counted(it, "episode") }),
        asides = watched(season),
        plot = season.summary,
        genres = emptyList(),
        settled = state.clearLogo != null,
        ready = state.model != null || (state.episodes != null && state.nextUp == null),
        pills = controls.pills,
        more = controls.more,
        panel = null,
        rows = listOf(titleRow(EPISODES_ROW, "Episodes", episodes)).filter { it.entries.isNotEmpty() },
        startCards = listOfNotNull(state.nextUp?.let { EPISODES_ROW to it.ratingKey }).toMap(),
    )
}
