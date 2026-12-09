package com.garulf.overwatch.plex.ui

import com.garulf.overwatch.plex.play.audio
import com.garulf.overwatch.plex.play.subtitle
import org.junit.Assert.assertEquals
import org.junit.Test

class StreamOptionsTest {
    @Test
    fun offIsTheZeroStreamId() {
        val options = subtitleOptions(listOf(subtitle(21, "English")))
        assertEquals(listOf<Pair<Long?, String>>(OFF_SUBTITLE_ID to "Off", 21L to "English"), options)
        assertEquals(0L, OFF_SUBTITLE_ID)
    }

    @Test
    fun noSelectedSubtitleChecksOff() {
        assertEquals(OFF_SUBTITLE_ID, selectedSubtitleId(listOf(subtitle(21, "English"))))
        assertEquals(21L, selectedSubtitleId(listOf(subtitle(21, "English", selected = true))))
    }

    @Test
    fun currentAudioFallsBackToTheFirstTrack() {
        assertEquals(1L, selectedAudioId(listOf(audio(1, "English"), audio(2, "French"))))
        assertEquals(2L, selectedAudioId(listOf(audio(1, "English"), audio(2, "French", selected = true))))
    }
}
