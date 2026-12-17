package com.garulf.overwatch.plex.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import com.garulf.overwatch.plex.PlexPart
import com.garulf.overwatch.plex.PlexTrack
import com.garulf.overwatch.plex.StreamKind

private const val SIDECAR_PREFIX = "plex-sub-"

internal fun MediaItem.Builder.withSubtitles(part: PlexPart): MediaItem.Builder =
    setSubtitleConfigurations(part.tracks.mapNotNull { it.sidecar() })

private fun PlexTrack.sidecar(): MediaItem.SubtitleConfiguration? {
    if (kind != StreamKind.SUBTITLE || url == null) return null
    val mime = when (codec?.lowercase()) {
        "srt", "subrip" -> MimeTypes.APPLICATION_SUBRIP
        "vtt", "webvtt" -> MimeTypes.TEXT_VTT
        "ssa", "ass" -> MimeTypes.TEXT_SSA
        "ttml", "dfxp" -> MimeTypes.APPLICATION_TTML
        else -> return null
    }
    return MediaItem.SubtitleConfiguration.Builder(Uri.parse(url))
        .setId("$SIDECAR_PREFIX$id")
        .setMimeType(mime)
        .setLanguage(language)
        .setLabel(label)
        .build()
}

internal fun applyDirectTracks(player: Player, part: PlexPart, audioId: Long?, subtitleId: Long): Boolean {
    val current = player.trackSelectionParameters
    val updated = player.currentTracks.directSelection(current, part, audioId, subtitleId) ?: return false
    if (updated != current) player.trackSelectionParameters = updated
    return true
}

internal fun Tracks.directSelection(
    current: TrackSelectionParameters,
    part: PlexPart,
    audioId: Long?,
    subtitleId: Long,
): TrackSelectionParameters? {
    if (isEmpty) return current
    if (!isTypeSupported(C.TRACK_TYPE_VIDEO)) return null
    val audio = part.tracks.filter { it.kind == StreamKind.AUDIO }
    if ((audio.isNotEmpty() || containsType(C.TRACK_TYPE_AUDIO)) && !isTypeSupported(C.TRACK_TYPE_AUDIO)) return null

    val builder = current.buildUpon()
        .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, subtitleId == 0L)
    val selectedAudio = audioId ?: audio.firstOrNull { it.selected }?.id
    if (selectedAudio != null) {
        builder.setOverrideForType(overrideFor(C.TRACK_TYPE_AUDIO, audio, selectedAudio) ?: return null)
    }
    if (subtitleId != 0L) {
        val subtitles = part.tracks.filter { it.kind == StreamKind.SUBTITLE }
        builder.setOverrideForType(overrideFor(C.TRACK_TYPE_TEXT, subtitles, subtitleId) ?: return null)
    }
    return builder.build()
}

private class PlayerTrack(val group: Tracks.Group, val index: Int) {
    // Media3 prefixes merged format IDs with the source index.
    val id = group.getTrackFormat(index).id?.substringAfterLast(':')
}

@OptIn(UnstableApi::class)
private fun Tracks.overrideFor(type: Int, streams: List<PlexTrack>, id: Long): TrackSelectionOverride? {
    val chosen = streams.firstOrNull { it.id == id } ?: return null
    // Unsupported groups can move to the end. Progressive group IDs retain extraction order.
    val tracks = groups.filter { it.type == type }
        .sortedBy { it.mediaTrackGroup.id.substringAfterLast(':').toIntOrNull() ?: Int.MAX_VALUE }
        .flatMap { group -> (0 until group.length).map { PlayerTrack(group, it) } }
    val target = if (chosen.url != null) {
        tracks.firstOrNull { it.id == "$SIDECAR_PREFIX$id" } ?: return null
    } else {
        val embedded = streams.filter { it.url == null }
        val candidates = tracks.filterNot { it.id?.startsWith(SIDECAR_PREFIX) == true }
        if (embedded.size != candidates.size) return null
        val ordered = if (embedded.all { it.index != null }) embedded.sortedBy { it.index } else embedded
        candidates[ordered.indexOf(chosen)]
    }
    if (!target.group.isTrackSupported(target.index)) return null
    return TrackSelectionOverride(target.group.mediaTrackGroup, target.index)
}
