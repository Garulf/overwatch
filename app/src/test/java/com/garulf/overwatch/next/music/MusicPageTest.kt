package com.garulf.overwatch.next.music

import com.garulf.overwatch.music.MusicKind
import com.garulf.overwatch.music.MusicOrder
import com.garulf.overwatch.music.MusicShelf
import com.garulf.overwatch.music.MusicUiState
import com.garulf.overwatch.music.MusicView
import com.garulf.overwatch.music.musicItem
import com.garulf.overwatch.next.section.SectionLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MusicPageTest {
    private val albums = MusicView.Shelf(MusicShelf.ALBUMS)
    private val song = musicItem(MusicKind.SONG, "1", "Song")

    @Test
    fun aSongTwiceInAPlaylistKeepsTwoCards() {
        val inside = MusicView.Inside(musicItem(MusicKind.PLAYLIST, "p"))
        assertEquals(3, tiles(listOf(song, song, song), inside).map { it.key }.toSet().size)
        assertEquals(song.uri, tiles(listOf(song), inside).single().key)
    }

    @Test
    fun songsAreRowsAndTheRestAreCovers() {
        assertEquals(SectionLayout.SQUARES, albums.layout)
        assertEquals(SectionLayout.ROWS, MusicView.Shelf(MusicShelf.SONGS).layout)
        assertEquals(SectionLayout.ROWS, MusicView.Inside(musicItem(MusicKind.ALBUM, "a")).layout)
        assertEquals(SectionLayout.SQUARES, MusicView.Inside(musicItem(MusicKind.ARTIST, "a")).layout)
    }

    @Test
    fun theHeaderCountsAndTheMessageExplains() {
        fun view(state: MusicUiState) = sectionView(state, state.items?.let { tiles(it, state.view) })
        val one = view(MusicUiState(items = listOf(musicItem(MusicKind.ALBUM, "a")), loading = false))
        assertEquals("1 album", one.count)
        val waiting = view(MusicUiState(items = emptyList()))
        assertNull(waiting.entries)
        assertEquals("Loading music…", waiting.message)
        assertEquals("No albums in this library.", view(MusicUiState(items = emptyList(), loading = false)).message)
        val liked = MusicUiState(albums.copy(favorites = true), emptyList(), loading = false)
        assertEquals("No favorite albums.", view(liked).message)
        assertEquals(listOf("Favorites"), view(liked).narrowing)
        assertEquals("Offline.", view(MusicUiState(loading = false, failure = "Offline.")).message)
    }

    @Test
    fun lettersOnlyWhenSortedByName() {
        val items = tiles(listOf(musicItem(MusicKind.ALBUM, "a", "Abbey")), albums)
        assertEquals(listOf("Abbey"), letters(sectionView(MusicUiState(albums), items)))
        assertEquals(emptyList<String>(), letters(sectionView(MusicUiState(albums.copy(order = MusicOrder.ADDED)), items)))
    }

    @Test
    fun lengthsReadLikeAClock() {
        assertEquals("3:07", trackLength(187))
        assertEquals("1:02:30", trackLength(3750))
        assertNull(trackLength(null))
    }
}
