package com.garulf.overwatch.next.home

import androidx.compose.ui.unit.dp
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.hostOnlyEntry
import com.garulf.overwatch.games.steamEntry
import com.garulf.overwatch.home.ImageBackdrop
import com.garulf.overwatch.home.band.BandRow
import com.garulf.overwatch.home.band.BandRowKind
import com.garulf.overwatch.home.band.HomeBand
import com.garulf.overwatch.home.band.ThemedRowId
import com.garulf.overwatch.home.band.newPlexCard
import com.garulf.overwatch.home.band.recommendedCards
import com.garulf.overwatch.next.live.LiveTile
import com.garulf.overwatch.next.live.NO_SCHEDULE
import com.garulf.overwatch.next.ui.MarginSpec
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.next.ui.rowTop
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexDetail
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexRating
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.RatingSource
import com.garulf.overwatch.plex.live.Programme
import com.garulf.overwatch.plex.live.liveChannel
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.shelf.GameShelfEntry
import com.garulf.overwatch.shelf.MediaShelfEntry
import com.garulf.overwatch.shelf.ShelfEntry
import com.garulf.overwatch.shelf.ShelfItem
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val DAY = 24 * 60 * 60_000L
private const val NOW = 1_800_000_000_000L

class NextHomeModelTest {
    private val app = LaunchableApp("pkg.alpha", "Main", "Alpha", isLeanback = true)
    private val movie = plexItem("m1").copy(art = "/art/m1", year = 2019, durationMs = 127 * 60_000L)
    private val episode = plexItem("e1", kind = PlexKind.EPISODE).copy(
        title = "Pilot",
        art = "/art/e1",
        grandparentRatingKey = "s1",
        grandparentTitle = "Severance",
        parentIndex = 2,
        index = 4,
    )

    private fun rows(shelf: List<ShelfItem>, band: HomeBand, apps: List<LaunchableApp>? = null) =
        nextRows(shelf, band, apps) { "LAST PLAYED 2 H AGO" }

    @Test
    fun whatWasBeingWatchedComesBeforeOtherRecents() {
        val rows = rows(
            listOf(ShelfEntry(app, 1L, pinned = false), MediaShelfEntry(episode, 2L, "NEW EPISODE"), GameShelfEntry(steamEntry(620, "Portal 2"), 3L)),
            HomeBand(emptyList()),
        )
        assertEquals(listOf(CONTINUE_ROW, RECENT_ROW), rows.map { it.key })
        assertEquals(listOf("Severance"), rows[0].entries.map { it.title })
        assertEquals("New · S2 E4 · Pilot", rows[0].entries.single().subtitle)
        assertEquals(listOf("Alpha", "Portal 2"), rows[1].entries.map { it.title })
        assertEquals("Last played 2 h ago", rows[1].entries.last().subtitle)
    }

    @Test
    fun chosenRowsKeepTheirOrderAndAppsEndWithAllApps() {
        val band = HomeBand(
            listOf(
                BandRow(BandRowKind.RELEASES, listOf(newPlexCard(movie, ""))),
                BandRow(BandRowKind.APPS, emptyList()),
                BandRow(BandRowKind.SAVED_VIEW, listOf(newPlexCard(movie, "")), "Dad's Films"),
            ),
        )
        val rows = rows(emptyList(), band, listOf(app))
        assertEquals(listOf("Recent releases", "Apps", "Dad's Films"), rows.map { it.heading })
        assertEquals(listOf(NextShape.POSTER, NextShape.LANDSCAPE, NextShape.POSTER), rows.map { it.shape })
        assertEquals(listOf("Alpha", "All apps"), rows[1].entries.map { it.title })
    }

    @Test
    fun themedRowsShowPostersUnderTheirOwnHeading() {
        val id = ThemedRowId("heist", "Heist Movies")
        val row = rows(emptyList(), HomeBand(listOf(BandRow(id, listOf(newPlexCard(movie, "")))))).single()
        assertEquals("themed:heist", row.key)
        assertEquals("Heist Movies", row.heading)
        assertEquals(NextShape.POSTER, row.shape)
    }

    private val liveBand = HomeBand(listOf(BandRow(BandRowKind.LIVE, emptyList()), BandRow(BandRowKind.WHATS_NEW, listOf(newPlexCard(movie, "")))))

    private fun tile(key: String, picture: Any? = null, scheduled: Boolean = true) = LiveTile(
        liveChannel(key),
        now = Programme("Part 1", "Show $key", "About $key", NOW - 10 * 60_000L, NOW + 30 * 60_000L - 1, picture).takeIf { scheduled },
        next = null,
        favorite = false,
    )

    private fun liveRows(vararg tiles: LiveTile) =
        nextRows(emptyList(), liveBand, null, LiveNow(tiles.toList(), NOW) { "${(it - NOW + 1) / 60_000}" }) { "" }

    @Test
    fun theLiveRowSaysWhatIsOnAndEndsWithLiveTv() {
        val row = liveRows(tile("a"), tile("b", scheduled = false)).first()
        assertEquals("On now", row.heading)
        assertEquals(listOf("Show a", "Channel b", "Live TV"), row.entries.map { it.title })
        assertEquals(listOf("Channel a", NO_SCHEDULE, null), row.entries.map { it.subtitle })
        assertEquals(0.25f, row.entries.first().progress, 0.01f)
    }

    @Test
    fun withoutChannelsThereIsNoLiveRow() {
        assertEquals(listOf("WHATS_NEW"), liveRows().map { it.key })
        assertEquals(listOf("WHATS_NEW"), rows(emptyList(), liveBand).map { it.key })
    }

    @Test
    fun theHeroOffersTheFirstChannelWithAPictureAndTheGuide() {
        val slides = heroSlides(liveRows(tile("a"), tile("b", "https://example.test/b.jpg"), tile("c", "https://example.test/c.jpg")))
        assertEquals(listOf("Show b", "Title m1"), slides.map { it.title })
        val slide = slides.first()
        assertTrue(slide.canPlay)
        assertEquals("Watch" to "Guide", slide.playLabel to slide.detailsLabel)
        assertEquals("Details", slides.last().detailsLabel)
        assertEquals("About b", slide.summary)
        assertEquals(listOf("Channel b", "-9 to 30", "30 min left"), slideFacts(slide, null))
    }

    @Test
    fun aServerPictureIsAskedForInFullSize() {
        val slide = heroSlides(liveRows(tile("a", PlexArt("/art/live", PlexArtSizes.EPISODE)))).first()
        assertEquals(ImageBackdrop(PlexArt("/art/live", PlexArtSizes.HERO)), slide.art)
        assertEquals(slide.art, entryArt(slide.entry, ""))
    }

    @Test
    fun anEmptyHomeStillOffersAllApps() {
        assertEquals(listOf(NextEntry.AllApps), rows(emptyList(), HomeBand(emptyList())).single().entries)
    }

    @Test
    fun theHeroFeaturesTheFirstItemOfEachRowInOrder() {
        val games = recommendedCards(emptyList(), listOf(steamEntry(620, "Portal 2", lastPlayedAt = NOW - 30 * DAY, foreverMin = 900)), NOW, ZoneOffset.UTC)
        val other = movie.copy(ratingKey = "m2", title = "Second", art = "/art/m2")
        val band = HomeBand(
            listOf(
                BandRow(BandRowKind.WHATS_NEW, listOf(newPlexCard(episode, "Today"), newPlexCard(other, "Today"))),
                BandRow(BandRowKind.RECOMMENDED, games),
                BandRow(BandRowKind.APPS, emptyList()),
            ),
        )
        val slides = heroSlides(rows(listOf(MediaShelfEntry(movie, 1L, null)), band, listOf(app)))
        assertEquals(listOf("Title m1", "Severance", "Portal 2"), slides.map { it.title })
        assertTrue(slides.all { it.canPlay })
        assertEquals("steam:620", slides.last().game?.key)
        assertEquals("Play", slides.last().playLabel)
        assertEquals("Details", slides.last().openLabel)
    }

    @Test
    fun aRowMovesOnWhenItsFirstItemIsAlreadyFeaturedOrHasNoPicture() {
        val nextEpisode = episode.copy(ratingKey = "e2")
        val band = HomeBand(
            listOf(
                BandRow(BandRowKind.WHATS_NEW, listOf(newPlexCard(nextEpisode, "Today"), newPlexCard(plexItem("bare"), "Today"), newPlexCard(movie, "Today"))),
            ),
        )
        val shelf = listOf(MediaShelfEntry(episode, 1L, null), ShelfEntry(app, 2L, pinned = false), GameShelfEntry(steamEntry(620, "Portal 2"), 3L))
        assertEquals(listOf("Severance", "Portal 2", "Title m1"), heroSlides(rows(shelf, band)).map { it.title })
    }

    @Test
    fun aHostGamePlaysByItsLibraryKeyEvenWhenItBorrowsSteamArt() {
        val game = hostOnlyEntry("Portal 2").copy(artAppId = 620)
        val slide = heroSlides(rows(listOf(GameShelfEntry(game, 3L)), HomeBand(emptyList()))).single()
        assertTrue(slide.canPlay)
        assertEquals(game.key, slide.game?.key)
    }

    @Test
    fun aGameLightsTheRoomWithArtThatHasNoTitleOnIt() {
        val game = NextEntry.Recent(GameShelfEntry(steamEntry(620, "Portal 2"), 3L), subtitle = null)
        assertEquals(ImageBackdrop(SteamArt(620, SteamArtKind.HERO)), entryArt(game, "host"))
    }

    @Test
    fun titlesWithoutArtAreNotFeatured() {
        assertTrue(heroSlides(rows(listOf(MediaShelfEntry(plexItem("bare"), 1L, null)), HomeBand(emptyList()))).isEmpty())
    }

    @Test
    fun factsComeFromTheItemAndItsDetails() {
        val rich = PlexRichDetail(ratings = listOf(PlexRating(RatingSource.IMDB, critic = false, value = 7.52)), audio = "English (EAC3 5.1)")
        val slide = heroSlides(rows(listOf(MediaShelfEntry(movie, 1L, null)), HomeBand(emptyList()))).single()
        assertEquals(listOf("2019", "2 h 7 m"), slideFacts(slide, null))
        assertEquals(listOf("2019", "2 h 7 m", "7.5/10", "1080p", "5.1"), slideFacts(slide, detail(movie.copy(resolution = "1080"), rich)))
        assertEquals("4K", slideFacts(slide, detail(movie.copy(resolution = "4k"), null)).last())
    }

    @Test
    fun aStartedTitleResumes() {
        val slide = heroSlides(rows(listOf(MediaShelfEntry(movie.copy(viewOffsetMs = 5), 1L, null)), HomeBand(emptyList()))).single()
        assertEquals("Resume", slide.playLabel)
        assertEquals("Play", slide.copy(item = movie).playLabel)
    }

    @Test
    fun rowsStackByTheirOwnHeights() {
        val rows = listOf(
            NextRow("a", "A", listOf(NextEntry.AllApps)),
            NextRow("b", "B", listOf(NextEntry.AllApps), NextShape.POSTER),
            NextRow("c", "C", listOf(NextEntry.AllApps)),
        )
        assertEquals(0.dp, rowTop(rows, 0))
        assertEquals(208.5.dp, rowTop(rows, 1))
        assertEquals(466.5.dp, rowTop(rows, 2))
    }

    @Test
    fun theBarNamesFourSectionsAndPowerIsUnderMore() {
        val (shown, more) = barSections(MenuItem.entries)
        assertEquals(listOf(MenuItem.GAMES, MenuItem.MOVIES, MenuItem.TV_SHOWS, MenuItem.LIVE_TV), shown)
        assertEquals(listOf(MenuItem.YOUTUBE, MenuItem.MUSIC, MenuItem.CAMERAS, MenuItem.APPS, MenuItem.HOUSEHOLD, MenuItem.POWER), more)
        assertFalse(MenuItem.SETTINGS in shown + more)
    }

    @Test
    fun scrollingStopsAtTheMargins() {
        val spec = MarginSpec(100f)
        assertEquals(0f, spec.calculateScrollDistance(100f, 200f, 1000f), 0f)
        assertEquals(-50f, spec.calculateScrollDistance(50f, 200f, 1000f), 0f)
        assertEquals(60f, spec.calculateScrollDistance(760f, 200f, 1000f), 0f)
    }

    private fun detail(item: PlexItem, rich: PlexRichDetail?) =
        PlexDetail(item, partId = null, streams = emptyList(), versionCount = 1, onDeck = null, rich = rich)
}
