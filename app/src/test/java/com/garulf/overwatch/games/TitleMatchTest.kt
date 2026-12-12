package com.garulf.overwatch.games

import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.steam.StoreSearchItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

class StoreMatchTest {
    private fun item(id: Int, name: String, type: String = "app") = StoreSearchItem(type, id, name)

    @Test
    fun stripsEditionSuffixes() {
        assertEquals("the witcher 3 wild hunt", stripEdition(normalizeTitle("The Witcher 3: Wild Hunt - Complete Edition")))
        assertEquals("doom", stripEdition(normalizeTitle("DOOM (Game of the Year Edition)")))
        assertEquals("hades", stripEdition(normalizeTitle("Hades")))
    }

    @Test
    fun exactNameWinsOverTheTopHit() {
        val items = listOf(item(1145350, "Hades II"), item(1145360, "Hades"))
        assertEquals(1145360, pickStoreMatch("HADES", items))
    }

    @Test
    fun aSequelIsNotTheGame() {
        assertNull(pickStoreMatch("Hades", listOf(item(1145350, "Hades II"))))
    }

    @Test
    fun topHitAcceptedWhenOnlyTheEditionDiffers() {
        val items = listOf(item(292030, "The Witcher 3: Wild Hunt"), item(1, "The Witcher 3: Wild Hunt - Blood and Wine", "dlc"))
        assertEquals(292030, pickStoreMatch("The Witcher 3: Wild Hunt - Complete Edition", items))
    }

    @Test
    fun onlyAppsCount() {
        assertNull(pickStoreMatch("Hades", listOf(item(5, "Hades", "dlc"), item(6, "Hades Soundtrack", "music"))))
    }

    @Test
    fun noItemsNoMatch() {
        assertNull(pickStoreMatch("Hades", emptyList()))
    }

    @Test
    fun numeralsAreNotFolded() {
        assertNull(pickStoreMatch("Civilization VI", listOf(item(289070, "Sid Meier's Civilization VII"))))
    }
}
