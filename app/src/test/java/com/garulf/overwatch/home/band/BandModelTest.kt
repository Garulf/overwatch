package com.garulf.overwatch.home.band

import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.StreamTarget
import com.garulf.overwatch.household.HouseholdActivity
import com.garulf.overwatch.household.HouseholdCard
import com.garulf.overwatch.household.HouseholdState
import com.garulf.overwatch.household.LastLaunch
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexSession
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.steam.SteamPresence
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val DAY = 24 * 60 * 60_000L
private val NOW = Instant.parse("2026-12-10T15:00:00Z").toEpochMilli()
private val UTC = ZoneOffset.UTC

private fun movie(key: String, addedAt: Long?, title: String = "Movie $key", viewCount: Int = 0, offset: Long = 0L) =
    PlexItem(
        ratingKey = key, kind = PlexKind.MOVIE, title = title, titleSort = null, year = null, summary = null,
        thumb = "/thumb/$key", art = "/art/$key", durationMs = null, addedAt = addedAt, sectionKey = "1",
        parentRatingKey = null, grandparentRatingKey = null, parentTitle = null, grandparentTitle = null,
        grandparentThumb = null, grandparentArt = null, index = null, parentIndex = null, leafCount = null,
        childCount = null, resolution = null, viewOffsetMs = offset, viewCount = viewCount, lastViewedAt = null,
        viewedLeafCount = null,
    )

private fun episode(
    key: String,
    addedAt: Long,
    show: String = "Show A",
    showKey: String? = "show-a",
    title: String = "Pilot",
    season: Int? = 2,
    number: Int? = 5,
) = movie(key, addedAt, title).copy(
    kind = PlexKind.EPISODE,
    grandparentTitle = show,
    grandparentRatingKey = showKey,
    grandparentArt = "/show-art/$showKey",
    parentIndex = season,
    index = number,
)

private fun video(id: String, publishedAt: Long, channel: String = "chan-a") =
    YouTubeVideo(id, ChannelId(channel), "Channel $channel", "Video $id", publishedAt)

private fun steam(appId: Int, minutes: Int, lastPlayedAt: Long?, name: String = "Game $appId") =
    GameEntry("steam:$appId", name, SteamGame(appId, name, minutes, 0, lastPlayedAt), null, StreamTarget.None)

private fun profile(id: String, name: String) =
    Profile(ProfileId(id), name, AvatarArt.ORBIT, AccentColor.BLUE, pinHash = null, plexUser = null)

private fun session(title: String = "Show", season: Int? = null, episode: Int? = null, paused: Boolean = false) =
    PlexSession(1L, title, season, episode, null, null, null, paused, "/session-art")

class BandModelTest {
    @Test
    fun whatsNewMixesSourcesNewestFirst() {
        val cards = whatsNewCards(
            recent = listOf(movie("1", NOW - 2 * DAY), movie("2", NOW - 4 * DAY)),
            videos = listOf(video("v1", NOW - 1 * DAY), video("v2", NOW - 3 * DAY + 1, channel = "chan-b")),
            now = NOW,
            zone = UTC,
        )
        assertEquals(listOf("youtube:v1", "plex:1", "youtube:v2", "plex:2"), cards.map { it.key })
        assertEquals(listOf("NEW VIDEO", "NEW TO LIBRARY", "NEW VIDEO", "NEW TO LIBRARY"), cards.map { it.category })
        assertEquals("Yesterday", cards[0].dateLabel)
    }

    @Test
    fun whatsNewDropsItemsOlderThanSevenDays() {
        val cards = whatsNewCards(
            recent = listOf(movie("in", NOW - 7 * DAY), movie("out", NOW - 7 * DAY - 1), movie("none", null)),
            videos = emptyList(),
            now = NOW,
            zone = UTC,
        )
        assertEquals(listOf("plex:in"), cards.map { it.key })
    }

    @Test
    fun whatsNewDropsVideosOlderThanThreeDays() {
        val cards = whatsNewCards(
            recent = emptyList(),
            videos = listOf(video("in", NOW - 3 * DAY), video("out", NOW - 3 * DAY - 1, channel = "chan-b")),
            now = NOW,
            zone = UTC,
        )
        assertEquals(listOf("youtube:in"), cards.map { it.key })
    }

    @Test
    fun whatsNewCapsTwoEpisodesPerShow() {
        val cards = whatsNewCards(
            recent = listOf(
                episode("e1", NOW - 1 * DAY),
                episode("e2", NOW - 2 * DAY),
                episode("e3", NOW - 3 * DAY),
                episode("o1", NOW - 4 * DAY, show = "Show B", showKey = "show-b"),
            ),
            videos = emptyList(),
            now = NOW,
            zone = UTC,
        )
        assertEquals(listOf("plex:e1", "plex:e2", "plex:o1"), cards.map { it.key })
    }

    @Test
    fun whatsNewCapsTwoVideosPerChannel() {
        val cards = whatsNewCards(
            recent = emptyList(),
            videos = listOf(
                video("a1", NOW - 1 * DAY),
                video("a2", NOW - 2 * DAY),
                video("a3", NOW - 2 * DAY - 1),
                video("b1", NOW - 2 * DAY - 2, channel = "chan-b"),
            ),
            now = NOW,
            zone = UTC,
        )
        assertEquals(listOf("youtube:a1", "youtube:a2", "youtube:b1"), cards.map { it.key })
    }

    @Test
    fun whatsNewCapsTwelve() {
        val items = (1..15).map { movie("m$it", NOW - it * 1000L) }
        val cards = whatsNewCards(items, emptyList(), NOW, UTC)
        assertEquals(12, cards.size)
        assertEquals("plex:m1", cards.first().key)
        assertEquals("plex:m12", cards.last().key)
    }

    @Test
    fun whatsNewWithoutPlex() {
        val cards = whatsNewCards(emptyList(), listOf(video("v1", NOW - DAY)), NOW, UTC)
        assertEquals(listOf("youtube:v1"), cards.map { it.key })
        assertEquals(BandArt.Video("v1"), cards.single().art)
        assertEquals(BandTarget.Play(video("v1", NOW - DAY)), cards.single().target)
        assertEquals("Video v1", cards.single().title)
    }

    @Test
    fun episodeTitleFormat() {
        val cards = whatsNewCards(
            recent = listOf(
                episode("named", NOW - 1 * DAY, title = "The Pilot"),
                episode("blank", NOW - 2 * DAY, title = " ", season = 1, number = 3),
                episode("numbered", NOW - 3 * DAY, title = "Episode 7", season = 1, number = 7, showKey = "show-b"),
            ),
            videos = emptyList(),
            now = NOW,
            zone = UTC,
        )
        assertEquals(
            listOf("Show A S2 E5: \"The Pilot\"", "Show A S1 E3", "Show A S1 E7"),
            cards.map { it.title },
        )
        assertEquals(BandArt.Plex("/show-art/show-a"), cards.first().art)
        assertEquals("NEW EPISODE", cards.first().category)
    }

    @Test
    fun episodeOpensShowPage() {
        val card = whatsNewCards(listOf(episode("e1", NOW - DAY)), emptyList(), NOW, UTC).single()
        assertEquals(BandTarget.Open(Page.Show("show-a")), card.target)
    }

    @Test
    fun episodeWithoutShowKeyOpensDetails() {
        val card = whatsNewCards(listOf(episode("e1", NOW - DAY, showKey = null)), emptyList(), NOW, UTC).single()
        assertEquals(BandTarget.Open(Page.Details("e1")), card.target)
    }

    @Test
    fun movieOpensDetailsWithWideArt() {
        val card = whatsNewCards(listOf(movie("m1", NOW - DAY)), emptyList(), NOW, UTC).single()
        assertEquals(BandTarget.Open(Page.Details("m1")), card.target)
        assertEquals(BandArt.Plex("/art/m1"), card.art)
        assertEquals("Movie m1", card.title)
    }

    @Test
    fun recommendedSkipsRecentAndInProgress() {
        val cards = recommendedCards(
            unwatched = listOf(
                movie("recent", NOW - 7 * DAY + 1),
                movie("edge", NOW - 7 * DAY),
                movie("watched", NOW - 9 * DAY, viewCount = 1),
                movie("partway", NOW - 9 * DAY, offset = 1000),
                movie("ok", NOW - 10 * DAY),
                movie("undated", null),
            ),
            games = emptyList(),
            now = NOW,
            zone = UTC,
        )
        assertEquals(listOf("plex:ok"), cards.map { it.key })
        assertEquals("UNWATCHED IN YOUR LIBRARY", cards.single().category)
    }

    @Test
    fun recommendedBackToItRules() {
        val cards = recommendedCards(
            unwatched = emptyList(),
            games = listOf(
                steam(1, 300, NOW - 14 * DAY - 1),
                steam(2, 299, NOW - 20 * DAY),
                steam(3, 500, NOW - 14 * DAY),
                steam(4, 500, NOW - 365 * DAY),
                steam(5, 500, NOW - 365 * DAY + 1),
                steam(6, 500, null),
                steam(7, 900, NOW - 30 * DAY),
            ),
            now = NOW,
            zone = UTC,
        )
        assertEquals(listOf("game:steam:7", "game:steam:5", "game:steam:1"), cards.map { it.key })
        assertTrue(cards.all { it.category == "BACK TO IT" })
        assertEquals(BandArt.Steam(7), cards.first().art)
        assertEquals(BandTarget.Open(Page.Game("steam:7")), cards.first().target)
    }

    @Test
    fun recommendedInterleavesThenFills() {
        val movies = (1..10).map { movie("m$it", NOW - (10 + it) * DAY) }
        val games = (1..2).map { steam(it, 1000 - it, NOW - 30 * DAY) }
        val mixed = recommendedCards(movies, games, NOW, UTC).map { it.key }
        assertEquals(
            listOf(
                "plex:m1", "game:steam:1", "plex:m2", "game:steam:2", "plex:m3", "plex:m4",
                "plex:m5", "plex:m6", "plex:m7", "plex:m8",
            ),
            mixed,
        )

        val manyGames = (1..6).map { steam(it, 1000 - it, NOW - 30 * DAY) }
        val onlyGames = recommendedCards(emptyList(), manyGames, NOW, UTC)
        assertEquals(4, onlyGames.size)

        val full = recommendedCards(movies, manyGames, NOW, UTC)
        assertEquals(12, full.size)
        assertEquals(8, full.count { it.key.startsWith("plex:") })
        assertEquals(4, full.count { it.key.startsWith("game:") })
    }

    @Test
    fun recommendedIncludesUndatedVideosWithoutDisplacingEitherOtherSource() {
        val movies = (1..10).map { movie("m$it", NOW - (10 + it) * DAY) }
        val games = (1..6).map { steam(it, 1000 - it, NOW - 30 * DAY) }
        val previews = (1..14).map { video("v$it", 0).copy(channelTitle = null) }
        val cards = recommendedCards(movies, games, NOW, UTC, listOf(previews.first()) + previews)

        assertEquals(12, cards.size)
        assertEquals(
            listOf("plex:m1", "game:steam:1", "youtube:v1", "plex:m2", "game:steam:2", "youtube:v2"),
            cards.take(6).map { it.key },
        )
        assertEquals("YouTube", cards[2].subtitle)
        assertEquals("Recommended", cards[2].dateLabel)
        assertEquals(BandArt.Video("v1"), cards[2].art)
        assertEquals(BandTarget.Play(previews.first(), recommendation = true), cards[2].target)
        assertEquals(
            previews.take(12).map { "youtube:${it.videoId}" },
            recommendedCards(emptyList(), emptyList(), NOW, UTC, previews).map { it.key },
        )
    }

    @Test
    fun recommendedDateLabels() {
        val cards = recommendedCards(
            unwatched = listOf(movie("m1", Instant.parse("2026-12-01T10:00:00Z").toEpochMilli())),
            games = listOf(steam(1, 600, Instant.parse("2026-11-20T10:00:00Z").toEpochMilli())),
            now = NOW,
            zone = UTC,
        )
        assertEquals("Added Tue, December 1", cards[0].dateLabel)
        assertEquals("Last played Nov 20", cards[1].dateLabel)
    }

    @Test
    fun householdCardsSkipYouAndLabelActivity() {
        val me = profile("me", "Me")
        val state = HouseholdState(
            cards = listOf(
                HouseholdCard(me, you = true, activity = HouseholdActivity.LastHere(LastLaunch("Mine", 1L))),
                HouseholdCard(profile("a", "Ann"), false, HouseholdActivity.Watching(session("Show", 1, 2))),
                HouseholdCard(profile("b", "Bo"), false, HouseholdActivity.Watching(session("Movie", paused = true))),
                HouseholdCard(profile("c", "Cy"), false, HouseholdActivity.Playing(SteamPresence("s", "Portal", 400))),
                HouseholdCard(profile("d", "Di"), false, HouseholdActivity.Playing(SteamPresence("s", "Quake", null))),
                HouseholdCard(profile("e", "Ed"), false, HouseholdActivity.LastHere(LastLaunch("Netflix", 1L))),
                HouseholdCard(profile("f", "Flo"), false, HouseholdActivity.LastHere(LastLaunch(null, 1L))),
                HouseholdCard(profile("g", "Gus"), false, null),
            ),
            partial = false,
        )
        val cards = householdCards(state)
        assertEquals(
            listOf("household:a", "household:b", "household:c", "household:d", "household:e", "household:f", "household:g"),
            cards.map { it.key },
        )
        assertEquals(listOf("Ann", "Bo", "Cy", "Di", "Ed", "Flo", "Gus"), cards.map { it.dateLabel })
        assertEquals(
            listOf("Show S1 E2", "Movie", "Portal", "Quake", "Netflix", "Nothing yet", "Nothing yet"),
            cards.map { it.title },
        )
        assertEquals(
            listOf("WATCHING NOW", "PAUSED", "PLAYING NOW", "PLAYING NOW", "LAST HERE", "", ""),
            cards.map { it.category },
        )
        assertEquals(BandArt.Plex("/session-art"), cards[0].art)
        assertEquals(BandArt.Steam(400), cards[2].art)
        assertEquals(BandArt.Avatar(profile("d", "Di")), cards[3].art)
        assertEquals(BandArt.Avatar(profile("e", "Ed")), cards[4].art)
        assertEquals(BandArt.Avatar(profile("f", "Flo")), cards[5].art)
        assertEquals(BandArt.Avatar(profile("g", "Gus")), cards[6].art)
        assertTrue(cards.all { it.target == BandTarget.Household })
    }

    @Test
    fun watchingWithoutSessionArtFallsBackToAvatar() {
        val artless = PlexSession(1L, "Show", null, null, null, null, null, false, null)
        val state = HouseholdState(
            cards = listOf(HouseholdCard(profile("a", "Ann"), false, HouseholdActivity.Watching(artless))),
            partial = false,
        )
        assertEquals(BandArt.Avatar(profile("a", "Ann")), householdCards(state).single().art)
    }

    @Test
    fun householdCountCountsUnpausedAndPlaying() {
        val state = HouseholdState(
            cards = listOf(
                HouseholdCard(profile("me", "Me"), true, HouseholdActivity.Watching(session())),
                HouseholdCard(profile("a", "Ann"), false, HouseholdActivity.Watching(session())),
                HouseholdCard(profile("b", "Bo"), false, HouseholdActivity.Watching(session(paused = true))),
                HouseholdCard(profile("c", "Cy"), false, HouseholdActivity.Playing(SteamPresence("s", "Portal", 400))),
                HouseholdCard(profile("d", "Di"), false, HouseholdActivity.LastHere(LastLaunch("X", 1L))),
                HouseholdCard(profile("e", "Ed"), false, null),
            ),
            partial = false,
        )
        assertEquals(2, householdCount(state))
    }

    @Test
    fun bandHidesHouseholdWithOneProfile() {
        val state = HouseholdState(
            listOf(HouseholdCard(profile("a", "Ann"), false, HouseholdActivity.Watching(session()))),
            partial = false,
        )
        val new = listOf(rowCard("new"))
        val picks = listOf(rowCard("pick"))
        val one = homeBand(1, new, picks, state)
        assertEquals(listOf(BandRowKind.WHATS_NEW, BandRowKind.RECOMMENDED), one.rows.map { it.kind })
        assertEquals(0, one.householdCount)

        val two = homeBand(2, new, picks, state)
        assertEquals(listOf(BandRowKind.WHATS_NEW, BandRowKind.HOUSEHOLD, BandRowKind.RECOMMENDED), two.rows.map { it.kind })
        assertEquals(1, two.householdCount)
        assertEquals(listOf("household:a"), two.cards(BandRowKind.HOUSEHOLD).map { it.key })

        val noState = homeBand(2, new, picks, null)
        assertEquals(emptyList<BandCard>(), noState.cards(BandRowKind.HOUSEHOLD))
        assertEquals(listOf(BandRowKind.WHATS_NEW, BandRowKind.RECOMMENDED), noState.rows.map { it.kind })
    }

    @Test
    fun bandLeavesOutEmptyRows() {
        val band = homeBand(1, emptyList(), listOf(rowCard("pick")), null)
        assertEquals(listOf(BandRowKind.RECOMMENDED), band.rows.map { it.kind })
        assertEquals(emptyList<BandRow>(), homeBand(1, emptyList(), emptyList(), null).rows)
    }

    private fun rowCard(key: String) = BandCard(key, "Today", key, "", BandArt.Plex(null), BandTarget.Household, "", null)

    @Test
    fun capPerGroupFallsBackToShowTitleWithoutShowKey() {
        val cards = whatsNewCards(
            recent = listOf(
                episode("n1", NOW - 1 * DAY, show = "Show N", showKey = null),
                episode("n2", NOW - 2 * DAY, show = "Show N", showKey = null),
                episode("n3", NOW - 3 * DAY, show = "Show N", showKey = null),
                episode("m1", NOW - 4 * DAY, show = "Show M", showKey = null),
            ),
            videos = emptyList(),
            now = NOW,
            zone = UTC,
        )
        assertEquals(listOf("plex:n1", "plex:n2", "plex:m1"), cards.map { it.key })
    }

    @Test
    fun bandCardSubtitlesAndSummaries() {
        val film = movie("film", NOW - 1 * DAY).copy(year = 2024, summary = "A film.")
        val undated = movie("undated", NOW - 1 * DAY)
        val newEpisode = episode("ep", NOW - 1 * DAY, show = "Show A").copy(summary = "An episode.")
        val named = video("named", NOW - 1 * DAY)
        val unnamed = video("unnamed", NOW - 1 * DAY, channel = "chan-b").copy(channelTitle = null)
        val new = whatsNewCards(listOf(film, undated, newEpisode), listOf(named, unnamed), NOW, UTC).associateBy { it.key }
        assertEquals("Movie \u00B7 2024" to "A film.", new.getValue("plex:film").let { it.subtitle to it.summary })
        assertEquals("Movie" to null, new.getValue("plex:undated").let { it.subtitle to it.summary })
        assertEquals("Show A" to "An episode.", new.getValue("plex:ep").let { it.subtitle to it.summary })
        assertEquals("Channel chan-a" to null, new.getValue("youtube:named").let { it.subtitle to it.summary })
        assertEquals("YouTube" to null, new.getValue("youtube:unnamed").let { it.subtitle to it.summary })

        val old = movie("old", NOW - 30 * DAY).copy(year = 1999, summary = "Old film.")
        val game = steam(7, 600, NOW - 30 * DAY)
        val picks = recommendedCards(listOf(old), listOf(game), NOW, UTC).associateBy { it.key }
        assertEquals("Movie \u00B7 1999" to "Old film.", picks.getValue("plex:old").let { it.subtitle to it.summary })
        assertEquals("Steam" to null, picks.getValue("game:steam:7").let { it.subtitle to it.summary })

        val household = householdCards(
            HouseholdState(
                cards = listOf(
                    HouseholdCard(profile("a", "Ann"), false, HouseholdActivity.Watching(session("Show").copy(player = "Den TV"))),
                    HouseholdCard(profile("b", "Bo"), false, HouseholdActivity.Watching(session("Movie"))),
                    HouseholdCard(profile("c", "Cy"), false, HouseholdActivity.Playing(SteamPresence("s", "Portal", 400))),
                    HouseholdCard(profile("d", "Di"), false, HouseholdActivity.LastHere(LastLaunch("Netflix", 1L))),
                    HouseholdCard(profile("e", "Ed"), false, HouseholdActivity.LastHere(LastLaunch(null, 1L))),
                    HouseholdCard(profile("f", "Flo"), false, null),
                ),
                partial = false,
            ),
        )
        assertEquals(listOf("Den TV", "Plex", "Steam", "On this TV", "", ""), household.map { it.subtitle })
        assertTrue(household.all { it.summary == null })
    }
}
