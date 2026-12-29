package com.garulf.overwatch.next.player

import org.junit.Assert.assertEquals
import org.junit.Test

class ChapterStartsTest {
    @Test
    fun aVideoWithoutChaptersIsOnePiece() = assertEquals(listOf(0f), chapterStarts(emptyList(), 100))

    @Test
    fun theFirstChapterStartsTheBarOnce() = assertEquals(listOf(0f, 0.25f, 0.5f), chapterStarts(listOf(0, 25, 50), 100))

    @Test
    fun chaptersPastTheEndAreLeftOut() = assertEquals(listOf(0f, 0.5f), chapterStarts(listOf(50, 100, 180), 100))

    @Test
    fun anUnknownLengthIsOnePiece() = assertEquals(listOf(0f), chapterStarts(listOf(25), 0))
}
