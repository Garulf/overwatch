package com.garulf.overwatch.games.ui

import com.garulf.overwatch.games.ArtPin
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.StreamTarget
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.ui.formatTwoWeeks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GameFormatTest {
    @Test
    fun twoWeeksReadsAsHours() {
        assertEquals("3.6 HRS", formatTwoWeeks(216))
        assertEquals("1.0 HRS", formatTwoWeeks(60))
    }

    @Test
    fun twoWeeksHasAFloor() {
        assertEquals("0.1 HRS", formatTwoWeeks(6))
        assertEquals("0.1 HRS", formatTwoWeeks(1))
    }

    @Test
    fun twoWeeksRoundsHalfUp() = assertEquals("0.1 HRS", formatTwoWeeks(3))

    @Test
    fun playTimeZeroIsNull() = assertNull(formatPlayTime(0))

    @Test
    fun playTimeOneMinuteIsSingular() = assertEquals("1 minute", formatPlayTime(1))

    @Test
    fun playTimeUnderAnHourIsMinutes() = assertEquals("35 minutes", formatPlayTime(35))

    @Test
    fun playTimeAnHourOrMoreIsHours() {
        assertEquals("42.5 hours", formatPlayTime(2550))
        assertEquals("1.0 hours", formatPlayTime(60))
    }
}

class SteamArtFieldTest {
    private val hostOnly = GameEntry("hostapp:hades", "Hades", null, HostApp("3", "Hades", false), StreamTarget.PerGame(HostApp("3", "Hades", false)), 1145360)

    @Test
    fun digitsPinTheApp() {
        assertEquals(SteamIdInput.Pin(1145360), parseSteamIdInput(" 1145360 "))
    }

    @Test
    fun zeroMeansNoSteamArt() {
        assertEquals(SteamIdInput.None, parseSteamIdInput("0"))
        assertEquals(SteamIdInput.None, parseSteamIdInput("000"))
    }

    @Test
    fun blankClears() {
        assertEquals(SteamIdInput.Clear, parseSteamIdInput("  "))
    }

    @Test
    fun anythingElseIsRefused() {
        listOf("abc", "12a", "-5", "99999999999", "1 2").forEach { assertEquals(it, SteamIdInput.Invalid, parseSteamIdInput(it)) }
    }

    @Test
    fun hostOnlyAppsGetAFieldShowingTheIdInUse() {
        assertEquals("1145360", steamArtField(hostOnly) {}?.initial)
        assertEquals("", steamArtField(hostOnly.copy(artAppId = null)) {}?.initial)
    }

    @Test
    fun ownedGamesAndBigPictureGetNone() {
        val owned = GameEntry("steam:440", "Team Fortress 2", tf2, tf2App, StreamTarget.PerGame(tf2App))
        assertNull(steamArtField(owned) {})
        val bigPicture = HostApp("1", "Steam Big Picture", false)
        assertNull(steamArtField(GameEntry("hostapp:steam-big-picture", bigPicture.title, null, bigPicture, StreamTarget.PerGame(bigPicture))) {})
    }

    @Test
    fun savingPinsOrClears() {
        val pinned = mutableListOf<ArtPin>()
        val field = steamArtField(hostOnly) { pinned += it }!!
        field.onSave(SteamIdInput.Pin(5))
        field.onSave(SteamIdInput.None)
        field.onSave(SteamIdInput.Clear)
        field.onSave(SteamIdInput.Invalid)
        assertEquals(listOf(ArtPin.App(5), ArtPin.NoArt, ArtPin.Automatic), pinned)
    }
}
