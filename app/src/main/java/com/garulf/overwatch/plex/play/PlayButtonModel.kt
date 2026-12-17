package com.garulf.overwatch.plex.play

import com.garulf.overwatch.plex.PlexDetail
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.StreamKind

const val PLEX_CHOICES_TITLE = "How to watch"

enum class PlayOption { RESUME, FROM_START, PLEX_APP }

enum class PlayAction { AUDIO_SUBTITLES, MARK_WATCHED, MARK_UNWATCHED, GO_TO_SHOW }

data class LinkCapabilities(val autoplay: Boolean, val startAt: Boolean)

sealed interface PlayRow {
    data class Pick(val option: PlayOption, val label: String, val tag: String?) : PlayRow
    data class Action(val action: PlayAction, val label: String, val tag: String? = null) : PlayRow
    data object Divider : PlayRow
}

data class PlayButtonModel(
    val label: String,
    val how: String,
    val default: PlayOption,
    val rows: List<PlayRow>,
    val resuming: Boolean = false,
)

fun playButtonModel(
    item: PlexItem,
    detail: PlexDetail?,
    stored: PlayOption?,
    caps: LinkCapabilities,
    suffix: String = "",
    builtIn: Boolean = false,
): PlayButtonModel {
    val started = item.viewOffsetMs > 0
    val picks = picks(item, started, caps, suffix, builtIn)
    val default = if (builtIn) {
        PlayOption.RESUME
    } else {
        picks.firstOrNull { it.option == stored }?.option ?: picks.first().option
    }
    val resuming = started && default != PlayOption.FROM_START
    val verb = if (resuming) "Resume" else "Play"
    val fromStart = if (default == PlayOption.FROM_START) "from the start " else ""
    return PlayButtonModel(
        label = verb + suffix,
        how = if (builtIn) "in Overwatch" else fromStart + "in the Plex app",
        default = default,
        rows = picks + PlayRow.Divider + actions(item, detail, suffix),
        resuming = resuming,
    )
}

private fun picks(item: PlexItem, started: Boolean, caps: LinkCapabilities, suffix: String, builtIn: Boolean): List<PlayRow.Pick> =
    listOfNotNull(
        PlayRow.Pick(
            PlayOption.RESUME,
            (if (started) "Resume" else "Play") + suffix,
            if (started) formatTimeLeft(item)?.let { "$it LEFT" } else null,
        ).takeIf { builtIn || caps.autoplay },
        PlayRow.Pick(PlayOption.FROM_START, "Play from beginning", null)
            .takeIf { started && (builtIn || caps.autoplay && caps.startAt) },
        PlayRow.Pick(PlayOption.PLEX_APP, if (builtIn) "Open in Plex app" else "Play in Plex app", null),
    )

private fun actions(item: PlexItem, detail: PlexDetail?, suffix: String): List<PlayRow.Action> = listOfNotNull(
    detail?.let(::audioAndSubtitles),
    if (item.viewCount > 0) {
        PlayRow.Action(PlayAction.MARK_UNWATCHED, "Mark$suffix as unwatched")
    } else {
        PlayRow.Action(PlayAction.MARK_WATCHED, "Mark$suffix as watched")
    },
)

private fun audioAndSubtitles(detail: PlexDetail): PlayRow.Action? {
    val audio = detail.streams.filter { it.kind == StreamKind.AUDIO }
    val subtitles = detail.streams.filter { it.kind == StreamKind.SUBTITLE }
    if (audio.size <= 1 && subtitles.isEmpty()) return null
    val audioLabel = (audio.firstOrNull { it.selected } ?: audio.firstOrNull())?.label ?: "Default"
    val subtitleLabel = subtitles.firstOrNull { it.selected }?.label ?: "Off"
    return PlayRow.Action(PlayAction.AUDIO_SUBTITLES, "Audio and subtitles...", "$audioLabel \u00b7 $subtitleLabel")
}
