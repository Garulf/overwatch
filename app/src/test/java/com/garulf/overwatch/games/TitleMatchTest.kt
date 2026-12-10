package com.garulf.overwatch.games

import com.garulf.overwatch.gamestream.HostApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleMatchTest {
    @Test
    fun matchesTrademarkedTitles() {
        assertEquals(normalizeTitle("Doom Eternal"), normalizeTitle("DOOM Eternal™"))
    }

    @Test
    fun stripsAccents() {
        assertEquals("cafe unicode", normalizeTitle("Café Ünïcode"))
    }

    @Test
    fun punctuationToSpaces() {
        assertEquals("half life alyx", normalizeTitle("Half-Life: Alyx"))
    }

    @Test
    fun bigPictureTitles() {
        listOf("Steam", "Steam Big Picture", "Steam Big Picture Mode", "Big Picture").forEach {
            assertTrue(it, isBigPictureApp(HostApp("1", it, false)))
        }
        assertFalse(isBigPictureApp(HostApp("1", "Steam Deck Tool", false)))
    }

    @Test
    fun kanaDakutenSurvivesNormalization() {
        assertTrue(normalizeTitle("ペルソナ") != normalizeTitle("ヘルソナ"))
        assertEquals("ペルソナ", normalizeTitle("ペルソナ"))
    }

    @Test
    fun emptyTitleKeyedByAppId() {
        assertEquals("", normalizeTitle("™™"))
        assertEquals("hostapp:id-5", hostAppKey(HostApp("5", "™™", false)))
    }

    @Test
    fun hostAppKeySlug() {
        assertEquals("hostapp:cafe-unicode", hostAppKey(HostApp("1", "Café Ünïcode", false)))
    }
}
