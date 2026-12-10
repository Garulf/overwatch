package com.garulf.overwatch.games.ui

import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.steam.SteamStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HostStripTextTest {
    private val titles = mapOf("7" to "Portal 2")::get

    private fun text(state: HostState, name: String? = "albedo") = hostStripText(state, name, titles)

    @Test
    fun awake() = assertEquals("albedo · Awake", text(awake))

    @Test
    fun streamingAKnownTitle() =
        assertEquals("albedo · Streaming Portal 2", text(HostState.Awake(info.copy(currentGame = "7"), paired = true)))

    @Test
    fun streamingAnUnknownTitleIsJustAwake() =
        assertEquals("albedo · Awake", text(HostState.Awake(info.copy(currentGame = "99"), paired = true)))

    @Test
    fun asleep() = assertEquals("albedo · Asleep", text(HostState.Asleep))

    @Test
    fun waking() = assertEquals("albedo · Waking...", text(HostState.Waking))

    @Test
    fun checking() = assertEquals("albedo · Checking...", text(HostState.Checking))

    @Test
    fun notPaired() = assertEquals("albedo · Not paired", text(HostState.Awake(info, paired = false)))

    @Test
    fun notSetUp() = assertEquals("No gaming PC set up", text(HostState.NotSetUp))

    @Test
    fun unnamedHostFallsBackToYourPc() = assertEquals("your PC · Asleep", text(HostState.Asleep, name = null))

    @Test
    fun dotIsGreenWhenAwakeBlueWhenStreamingGreyOtherwise() {
        assertEquals(HostDot.AWAKE, hostDot(awake))
        assertEquals(HostDot.STREAMING, hostDot(HostState.Awake(info.copy(currentGame = "7"), paired = true)))
        assertEquals(HostDot.IDLE, hostDot(HostState.Asleep))
        assertEquals(HostDot.IDLE, hostDot(HostState.Checking))
        assertEquals(HostDot.IDLE, hostDot(HostState.Awake(info, paired = false)))
    }

    @Test
    fun wakePillOnlyWhenAsleepAndWakeable() {
        assertEquals(true, showsWakePill(HostState.Asleep, canWake = true))
        assertEquals(false, showsWakePill(HostState.Asleep, canWake = false))
        assertEquals(false, showsWakePill(HostState.Waking, canWake = true))
        assertEquals(false, showsWakePill(awake, canWake = true))
    }

    @Test
    fun steamNotes() {
        assertEquals("Steam didn't accept the API key. Check it in Settings.", steamNote(SteamStatus.KeyRejected, hasCache = false))
        assertEquals("This Steam profile's game details are private.", steamNote(SteamStatus.Private, hasCache = true))
        assertEquals("Couldn't reach Steam. Showing what was saved.", steamNote(SteamStatus.Unreachable, hasCache = true))
        assertNull(steamNote(SteamStatus.Unreachable, hasCache = false))
        assertNull(steamNote(SteamStatus.Ready, hasCache = true))
        assertNull(steamNote(SteamStatus.NotSetUp, hasCache = false))
        assertNull(steamNote(SteamStatus.Loading, hasCache = false))
    }

    @Test
    fun signedOutOnlyWhenSteamIsNotSetUpAndNoHostIsAnswering() {
        assertEquals(true, showsSignedOut(null, SteamStatus.NotSetUp, HostState.NotSetUp))
        assertEquals(true, showsSignedOut(null, SteamStatus.NotSetUp, HostState.Asleep))
        assertEquals(false, showsSignedOut(null, SteamStatus.NotSetUp, awake))
        assertEquals(false, showsSignedOut(null, SteamStatus.NotSetUp, HostState.Checking))
        assertEquals(false, showsSignedOut(null, SteamStatus.Loading, HostState.NotSetUp))
        assertEquals(false, showsSignedOut(null, SteamStatus.KeyRejected, HostState.NotSetUp))
        assertEquals(false, showsSignedOut(emptyList(), SteamStatus.NotSetUp, HostState.NotSetUp))
    }

    @Test
    fun statLines() {
        val now = java.time.Instant.parse("2026-12-09T12:00:00Z")
        val zone = java.time.ZoneOffset.UTC
        fun played(at: String) = tf2.copy(playtime2WeeksMin = 0, lastPlayedAt = java.time.Instant.parse(at).toEpochMilli())
        assertEquals("LAST TWO WEEKS: 3.6 HRS", gameStatLine(tf2, now, zone))
        assertEquals("NOT PLAYED YET", gameStatLine(tf2.copy(playtimeForeverMin = 0, playtime2WeeksMin = 0, lastPlayedAt = null), now, zone))
        assertEquals("LAST PLAYED 11 HRS AGO", gameStatLine(played("2026-12-09T01:00:00Z"), now, zone))
        assertEquals("LAST PLAYED YESTERDAY", gameStatLine(played("2026-12-08T09:00:00Z"), now, zone))
        assertEquals("LAST PLAYED 3 DAYS AGO", gameStatLine(played("2026-12-06T09:00:00Z"), now, zone))
        assertEquals("LAST PLAYED 6 DAYS AGO", gameStatLine(played("2026-12-02T13:00:00Z"), now, zone))
        assertEquals("LAST PLAYED DEC 2", gameStatLine(played("2026-12-02T11:00:00Z"), now, zone))
        assertEquals("LAST PLAYED NOV 9", gameStatLine(played("2026-11-09T09:00:00Z"), now, zone))
        assertNull(gameStatLine(null, now, zone))
    }

    @Test
    fun gameCountIsSingularForOne() {
        assertEquals("1 game", gameCountLabel(1))
        assertEquals("0 games", gameCountLabel(0))
        assertEquals("24 games", gameCountLabel(24))
    }

    @Test
    fun lastPlayedColumnIsHiddenWithoutADate() {
        val now = java.time.Instant.parse("2026-12-09T12:00:00Z")
        val zone = java.time.ZoneOffset.UTC
        assertNull(lastPlayedStat(null, now, zone))
        assertNull(lastPlayedStat(tf2.copy(lastPlayedAt = null), now, zone))
        assertEquals("Today", lastPlayedStat(tf2.copy(lastPlayedAt = now.toEpochMilli()), now, zone))
    }

    @Test
    fun noteLinesKeepTheSteamNoteAndTheMessage() {
        assertEquals(
            listOf("This Steam profile's game details are private.", "msg"),
            headerNotes(SteamStatus.Private, total = 3, message = "msg"),
        )
        assertEquals(listOf("msg"), headerNotes(SteamStatus.Ready, total = null, message = "msg"))
    }

    @Test
    fun unreachableNoteDependsOnTheTotalNotTheFilteredList() {
        assertEquals(listOf("Couldn't reach Steam. Showing what was saved."), headerNotes(SteamStatus.Unreachable, total = 5, message = null))
        assertEquals(emptyList<String>(), headerNotes(SteamStatus.Unreachable, total = 0, message = null))
    }
}
