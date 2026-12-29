package com.garulf.overwatch.next.youtube

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import com.garulf.overwatch.home.ImageBackdrop
import com.garulf.overwatch.next.section.CardLook
import com.garulf.overwatch.next.section.CardPlaces
import com.garulf.overwatch.next.section.CardSection
import com.garulf.overwatch.next.section.INFO_WIDTH
import com.garulf.overwatch.next.section.SectionLayout
import com.garulf.overwatch.next.section.SectionNav
import com.garulf.overwatch.next.section.SectionShell
import com.garulf.overwatch.next.section.SectionView
import com.garulf.overwatch.next.section.SetupState
import com.garulf.overwatch.next.section.moreRow
import com.garulf.overwatch.next.section.rememberViewChoice
import com.garulf.overwatch.next.section.searchRow
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.ui.CardEntry
import com.garulf.overwatch.next.ui.CardPicture
import com.garulf.overwatch.next.ui.NextCard
import com.garulf.overwatch.next.ui.NextScreen
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.next.ui.RailOption
import com.garulf.overwatch.next.ui.RailRow
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.watchlater.watchClick
import com.garulf.overwatch.youtube.ThumbKind
import com.garulf.overwatch.youtube.VideoFilter
import com.garulf.overwatch.youtube.YouTubeThumb
import com.garulf.overwatch.youtube.itemKey
import com.garulf.overwatch.youtube.ui.ADD_CHANNELS_LABEL
import com.garulf.overwatch.youtube.ui.VideoCardUi
import com.garulf.overwatch.youtube.ui.YOUTUBE_SETTINGS_LABEL
import com.garulf.overwatch.youtube.ui.YouTubeSection
import com.garulf.overwatch.youtube.ui.YouTubeUiState
import com.garulf.overwatch.youtube.ui.YouTubeViewModel
import com.garulf.overwatch.youtube.ui.rememberVideoOptions
import com.garulf.overwatch.youtube.ui.youtubeEmptyText

private const val TITLE_LINES = 5

private data class VideoTile(val card: VideoCardUi) : CardEntry {
    override val key get() = card.video.itemKey
}

private data class VideoView(val section: YouTubeSection, val filter: VideoFilter?)

private val YouTubeUiState.view get() = VideoView(section, filter.takeIf { subscriptions })

@Composable
fun NextYouTubeScreen(
    viewModel: YouTubeViewModel,
    imageLoader: ImageLoader,
    sceneLoader: NextSceneLoader,
    overlayOpen: Boolean,
    onShellEvent: (ShellEvent) -> Unit,
    onAddChannels: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        onPauseOrDispose { viewModel.onPause() }
    }
    val nav = remember { SectionNav(MenuItem.YOUTUBE) }
    val places = rememberSaveable(saver = CardPlaces.Saver) { CardPlaces() }
    val view = remember(state) { videosView(state) }
    val choice = rememberViewChoice(view.id)
    val show = { matches: (VideoView) -> Boolean, change: () -> Unit ->
        if (matches(state.view)) {
            choice.forget()
            nav.focusContent()
        } else {
            choice.expect { it is VideoView && matches(it) }
            change()
            nav.hold()
        }
    }
    val links = nav.links(onShellEvent)
    val rows = listOfNotNull(
        searchRow(links),
        RailRow(
            "browse", NextGlyph.BROWSE, "Browse",
            value = state.section.nextLabel,
            options = YouTubeSection.entries.map { section ->
                RailOption(section.nextLabel, checked = section == state.section) {
                    show({ it.section == section }) { viewModel.setSection(section) }
                }
            },
        ),
        RailRow(
            "filter", NextGlyph.FILTER, "Filter",
            value = state.filter.nextLabel,
            options = state.filters.map { filter ->
                RailOption(filter.nextLabel, checked = filter == state.filter) {
                    show({ it.filter == filter }) { viewModel.setFilter(filter) }
                }
            },
        ).takeIf { state.subscriptions && !state.needsSetup },
        moreRow(emptyList(), links),
    )
    NextScreen {
        CardSection(
            section = MenuItem.YOUTUBE,
            view = view,
            isCurrent = { it.id == view.id && choice.hasArrived(view.id) },
            nav = nav,
            places = places,
            shell = SectionShell(overlayOpen, onShellEvent, sceneLoader),
            setup = setupFor(state, onAddChannels),
            note = state.message ?: state.note,
            rows = rows,
            look = CardLook<VideoTile>(
                layout = { SectionLayout.PICTURES },
                letters = { emptyList() },
                art = { ImageBackdrop(YouTubeThumb(it.card.video.videoId, ThumbKind.WIDE)) },
                click = { (card) ->
                    val label = if (card.resumeAtMs > 0) "Resume" else "Play"
                    Modifier.watchClick(rememberVideoOptions(card.video), { viewModel.play(card.video, card.resumeAtMs) }, label)
                },
                card = { (card), layout, focused, modifier ->
                    NextCard(
                        shape = layout.shape ?: NextShape.WIDE,
                        title = card.video.title,
                        subtitle = card.video.channelTitle,
                        focused = focused,
                        modifier = modifier,
                        progress = card.progress,
                        labelled = true,
                    ) {
                        CardPicture(YouTubeThumb(card.video.videoId, ThumbKind.CARD), card.video.title, imageLoader)
                    }
                },
                info = { VideoInfo(it.card) },
            ),
        )
    }
}

@Composable
private fun VideoInfo(card: VideoCardUi) {
    val tokens = LocalNextTokens.current
    Column(Modifier.width(INFO_WIDTH), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BasicText(card.video.title, style = NextType.row.copy(color = tokens.screen), maxLines = TITLE_LINES, overflow = TextOverflow.Ellipsis)
        card.video.channelTitle?.let {
            BasicText(it, style = NextType.action.copy(color = tokens.screen), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (card.dateLabel.isNotEmpty()) BasicText(card.dateLabel, style = NextType.meta.copy(color = tokens.dim), maxLines = 1)
    }
}

private val YouTubeSection.nextLabel: String
    get() = if (this == YouTubeSection.CONTINUE) "Continue watching" else label

private val VideoFilter.nextLabel: String
    get() = when (this) {
        VideoFilter.APP -> "YouTube app"
        VideoFilter.ALL -> "All uploads"
        VideoFilter.WEEK -> "This week"
    }

private fun videosView(state: YouTubeUiState): SectionView<VideoTile> {
    val cards = state.cards.takeUnless { state.needsSetup }
    return SectionView(
        id = state.view,
        place = "${state.section.name}:${state.view.filter?.name.orEmpty()}",
        title = state.section.nextLabel,
        entries = cards?.map(::VideoTile),
        message = youtubeEmptyText(state).orEmpty(),
        count = cards?.let { if (it.size == 1) "1 video" else "${it.size} videos" },
        narrowing = listOfNotNull(state.view.filter?.takeIf { it != VideoFilter.ALL }?.nextLabel),
    )
}

private fun setupFor(state: YouTubeUiState, onAction: () -> Unit): SetupState? {
    if (!state.needsSetup) return null
    val action = if (state.subscriptions) ADD_CHANNELS_LABEL else YOUTUBE_SETTINGS_LABEL
    return SetupState(youtubeEmptyText(state).orEmpty(), action, onAction)
}
