package com.garulf.overwatch.plex.player

import android.app.Application
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import com.garulf.overwatch.plex.PlexPart
import com.garulf.overwatch.plex.PlexTrack
import com.garulf.overwatch.plex.StreamKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DirectTracksTest {
    private val defaults = TrackSelectionParameters.DEFAULT
    private val video = group("0:0", MimeTypes.VIDEO_H264)
    private val audio = group("0:1", MimeTypes.AUDIO_AAC)
    private val english = PlexTrack(50, StreamKind.AUDIO, "English", false, "en", "aac", null, 1)
    private val spanish = english.copy(id = 55, index = 2, label = "Spanish", language = "es", selected = true)
    private val text = PlexTrack(90, StreamKind.SUBTITLE, "English", false, "en", "srt", null, 3)
    private val external = text.copy(id = 91, url = "https://server/library/streams/91.srt", index = null)

    private fun part(vararg tracks: PlexTrack) =
        PlexPart(0, 10, "https://server/library/parts/10/movie.mkv", 90000L, tracks.toList())

    private fun group(id: String, mime: String, formatId: String = id, supported: Boolean = true): Tracks.Group {
        val format = Format.Builder().setId(formatId).setSampleMimeType(mime).build()
        val support = if (supported) C.FORMAT_HANDLED else C.FORMAT_UNSUPPORTED_SUBTYPE
        return Tracks.Group(TrackGroup(id, format), false, intArrayOf(support), booleanArrayOf(false))
    }

    @Test
    fun externalTextFilesKeepPlexIdentifiersAndUnsupportedFilesAreSkipped() {
        val part = part(english, text, external, external.copy(id = 92, codec = "pgs"))
        val item = MediaItem.Builder().setUri(part.url).withSubtitles(part).build()
        val sub = requireNotNull(item.localConfiguration).subtitleConfigurations.single()
        assertEquals(external.url, sub.uri.toString())
        assertEquals(MimeTypes.APPLICATION_SUBRIP, sub.mimeType)
        assertEquals(external.label, sub.label)
        assertEquals(external.language, sub.language)
        val sidecar = group("1:0", MimeTypes.APPLICATION_MEDIA3_CUES, "1:${sub.id}")
        val embedded = group("0:2", MimeTypes.APPLICATION_MEDIA3_CUES)
        val tracks = Tracks(listOf(video, audio, sidecar, embedded))
        val selected = requireNotNull(tracks.directSelection(defaults, part, null, external.id))
        assertTrue(selected.overrides.containsKey(sidecar.mediaTrackGroup))
        assertFalse(C.TRACK_TYPE_TEXT in selected.disabledTrackTypes)
        assertNull(tracks.directSelection(defaults, part, null, 92))
        val embeddedChoice = requireNotNull(tracks.directSelection(selected, part, null, text.id))
        assertTrue(embeddedChoice.overrides.containsKey(embedded.mediaTrackGroup))
        assertFalse(embeddedChoice.overrides.containsKey(sidecar.mediaTrackGroup))
        val off = requireNotNull(tracks.directSelection(embeddedChoice, part, null, 0))
        assertTrue(C.TRACK_TYPE_TEXT in off.disabledTrackTypes)
        assertTrue(off.overrides.isEmpty())
    }

    @Test
    fun plexAudioUsesStreamOrderAndExplicitSelectionsReplaceTheServerDefault() {
        val part = part(spanish, english)
        val second = group("0:2", MimeTypes.AUDIO_AAC)
        val tracks = Tracks(listOf(video, audio, second))
        val chosen = requireNotNull(tracks.directSelection(defaults, part, null, 0))
        assertEquals(TrackSelectionOverride(second.mediaTrackGroup, 0), chosen.overrides.values.single())
        val changed = requireNotNull(tracks.directSelection(chosen, part, english.id, 0))
        assertEquals(TrackSelectionOverride(audio.mediaTrackGroup, 0), changed.overrides.values.single())
        assertEquals(changed, tracks.directSelection(changed, part, english.id, 0))
    }

    @Test
    fun anUnsupportedOrMissingChoiceNeverSilentlySelectsAnotherTrack() {
        val missingAudio = group("0:1", MimeTypes.AUDIO_DTS, supported = false)
        val supportedAudio = group("0:2", MimeTypes.AUDIO_AAC)
        val missingText = group("0:3", MimeTypes.APPLICATION_PGS, supported = false)
        val tracks = Tracks(listOf(video, supportedAudio, missingAudio, missingText))
        val part = part(english, spanish, text)
        assertNull(tracks.directSelection(defaults, part, english.id, 0))
        assertNull(tracks.directSelection(defaults, part, spanish.id, text.id))
        assertNull(tracks.directSelection(defaults, part, spanish.id, 999))
        assertNull(Tracks(listOf(video, audio)).directSelection(defaults, part, english.id, 0))
    }

    @Test
    fun waitingForTracksIsSafeButUnsupportedAudioOrVideoNeedsConversionEvenWithoutChoices() {
        assertEquals(defaults, Tracks.EMPTY.directSelection(defaults, part(), null, 0))
        val badVideo = group("0", MimeTypes.VIDEO_H264, supported = false)
        val badAudio = group("1", MimeTypes.AUDIO_DTS, supported = false)
        assertNull(Tracks(listOf(badVideo, audio)).directSelection(defaults, part(), null, 0))
        assertNull(Tracks(listOf(video, badAudio)).directSelection(defaults, part(), null, 0))
        assertNull(Tracks(listOf(video)).directSelection(defaults, part(english), null, 0))
    }
}
