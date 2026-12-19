package com.garulf.overwatch.sync.media

import com.garulf.overwatch.plex.play.PLEX_PACKAGE
import com.garulf.overwatch.plex.player.BuiltInState
import com.garulf.overwatch.profile.ProfileId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BuiltInTrackTest {
    private val signer = "c".repeat(64)
    private val viewer = PlexViewer("machine1", 1L, "d".repeat(64))
    private val state = BuiltInState(
        "s1", ProfileId("owner"), "123", "77", "Show · S1 E2", 1_200_000L, 60_000L, playing = true, buffering = false,
    )

    @Test fun builtInSessionIsAPlexTrackForTheActivePerson() {
        val playback = builtInPlayback(state, "owner", viewer, signer)!!
        assertEquals(
            Track(BUILT_IN_PLEX, signer, "123", "Show · S1 E2", 1_200_000L, viewer.account, server = "machine1", show = "77"),
            playback.track,
        )
        assertEquals(PlayerState.PLAYING, playback.state)
        assertEquals(60_000L, playback.positionMs)
        assertTrue(playback.canSeek && playback.canStop && playback.transferable())
        assertNull(builtInPlayback(state, "p12345678", viewer, signer))
        assertNull(builtInPlayback(state, "owner", null, signer))
    }

    @Test fun pausedAndBufferingSessionsKeepTheirState() {
        assertEquals(PlayerState.PAUSED, builtInPlayback(state.copy(playing = false), "owner", viewer, signer)!!.state)
        assertEquals(PlayerState.BUFFERING, builtInPlayback(state.copy(buffering = true), "owner", viewer, signer)!!.state)
    }

    @Test fun builtInAndAppTracksAreTheSamePlexItem() {
        val track = builtInPlayback(state, "owner", viewer, signer)!!.track!!
        assertEquals("plex:123", track.itemKey)
        assertEquals("plex://libraries/machine1/unmatched/tv/%2Flibrary%2Fmetadata%2F77", track.plexLink())
        assertTrue(track.matches(track.copy(title = "Renamed")))
        assertFalse(track.copy(server = null).valid())
    }

    @Test fun resumePicksTheTargetsPlayer() {
        val track = builtInPlayback(state, "owner", viewer, signer)!!.track!!
        val offer = Offer("0".repeat(36), track, 60_000L, playing = true, canStop = true)
        assertEquals(PlexTarget.BuiltIn("123", "machine1", 60_000L), plexTarget(offer, builtIn = true))
        assertEquals(PlexTarget.App(track.plexLink()), plexTarget(offer, builtIn = false))
        val fromApp = offer.copy(track = track.copy(packageName = PLEX_PACKAGE))
        assertEquals(PlexTarget.BuiltIn("123", "machine1", 60_000L), plexTarget(fromApp, builtIn = true))
    }

    @Test fun theBuiltInPlayerResumesPlexOffersFromEitherPlayer() {
        val track = builtInPlayback(state, "owner", viewer, signer)!!.track!!
        val offer = Offer("0".repeat(36), track, 60_000L, playing = true, canStop = true)
        assertTrue(resumesHere(offer, builtIn = true))
        assertFalse(resumesHere(offer, builtIn = false))
        val fromApp = offer.copy(track = track.copy(packageName = PLEX_PACKAGE))
        assertTrue(resumesHere(fromApp, builtIn = true))
        assertFalse(resumesHere(fromApp, builtIn = false))
        assertFalse(resumesHere(fromApp.copy(positionMs = null), builtIn = true))
        val other = Offer("0".repeat(36), Track("org.example.player", signer, "item", "Item", 600_000L), 1_000L, true, true)
        assertTrue(resumesHere(other, builtIn = false))
    }

    @Test fun offersBecomeBookmarksWithoutPresence() {
        val offer = Offer("1".repeat(36), builtInPlayback(state, "owner", viewer, signer)!!.track!!, 60_000L, true, true)
        val saved = parkedBookmark(null, "peer", "Den", Packet.Update(offer))
        assertEquals(Bookmark("peer", "Den", offer), saved)
        assertNull(parkedBookmark(saved, "peer", "Den", Packet.Update(null, offer.reference)))
        assertEquals(saved, parkedBookmark(saved, "peer", "Den", Packet.Update(null, "2".repeat(36))))
        assertEquals(saved, parkedBookmark(saved, "peer", "Den", Packet.Update(offer.copy(positionMs = 1_200_000L))))
        assertEquals(saved, parkedBookmark(saved, "other", "Kitchen", Packet.Update(null, offer.reference)))
        assertEquals(saved, parkedBookmark(saved, "peer", "Den", Packet.Update(offer.copy(reference = "short"))))
    }
}
