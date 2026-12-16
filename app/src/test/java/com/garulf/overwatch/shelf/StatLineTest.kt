package com.garulf.overwatch.shelf

import com.garulf.overwatch.games.steamEntry
import com.garulf.overwatch.games.hostOnlyEntry
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import org.junit.Assert.assertEquals
import org.junit.Test

class StatLineTest {
    private val zone = ZoneId.of("America/Chicago")
    private val now = Instant.parse("2026-12-08T18:00:00Z")

    private fun ago(d: Duration) = formatLastOpened(now.minus(d), now, zone)

    @Test fun neverOpened() = assertEquals("NOT OPENED YET", formatLastOpened(null, now, zone))
    @Test fun justNow() = assertEquals("LAST OPENED JUST NOW", ago(Duration.ofSeconds(20)))
    @Test fun minutes() = assertEquals("LAST OPENED 5 MIN AGO", ago(Duration.ofMinutes(5)))
    @Test fun oneHour() = assertEquals("LAST OPENED 1 HR AGO", ago(Duration.ofHours(1)))
    @Test fun twoHours() = assertEquals("LAST OPENED 2 HRS AGO", ago(Duration.ofHours(2)))
    @Test fun yesterdayBeatsHours() = assertEquals("LAST OPENED YESTERDAY", ago(Duration.ofHours(20)))
    @Test fun days() = assertEquals("LAST OPENED 3 DAYS AGO", ago(Duration.ofDays(3)))
    @Test fun olderUsesDate() = assertEquals("LAST OPENED NOV 28", ago(Duration.ofDays(10)))
    @Test fun lastYearAddsTheYear() = assertEquals("LAST OPENED DEC 1, 2025", ago(Duration.ofDays(372)))

    private val min = 60_000L

    private fun episode(offsetMin: Long = 0, season: Int? = 3, number: Int? = 4, lengthMin: Long = 46) =
        plexItem("1", PlexKind.EPISODE, viewOffsetMs = offsetMin * min)
            .copy(parentIndex = season, index = number, durationMs = lengthMin * min)

    @Test fun episodeStarted() = assertEquals("S3 · E4 · 18 MIN LEFT", formatMediaStat(episode(offsetMin = 28)))
    @Test fun episodeNotStarted() = assertEquals("S3 · E4 · 46 MIN", formatMediaStat(episode()))
    @Test fun episodeWithTag() = assertEquals("S1 · E8 · NEW · 46 MIN", formatMediaStat(episode(season = 1, number = 8), tag = "NEW EPISODE"))
    @Test fun movieStarted() =
        assertEquals("1 HR 12 MIN LEFT", formatMediaStat(plexItem("2", viewOffsetMs = 40 * min).copy(durationMs = 112 * min)))
    @Test fun movieNotStarted() = assertEquals("1 HR 52 MIN", formatMediaStat(plexItem("2").copy(durationMs = 112 * min)))
    @Test fun missingNumbersDropped() {
        assertEquals("E4 · 46 MIN", formatMediaStat(episode(season = null)))
        assertEquals("S3 · 46 MIN", formatMediaStat(episode(number = null)))
        assertEquals("46 MIN", formatMediaStat(episode(season = null, number = null)))
    }

    @Test fun twoWeeksStat() = assertEquals(
        "LAST TWO WEEKS: 3.6 HRS",
        formatGameStat(steamEntry(620, twoWeeksMin = 216), 1L, now, zone),
    )

    @Test fun lastPlayedStat() = assertEquals(
        "LAST PLAYED 3 DAYS AGO",
        formatGameStat(steamEntry(620), now.minus(Duration.ofDays(3)).toEpochMilli(), now, zone),
    )

    @Test fun neverPlayedStat() = assertEquals("NOT PLAYED YET", formatGameStat(steamEntry(620), null, now, zone))

    @Test fun hostOnlyGameUsesLaunchTime() = assertEquals(
        "LAST PLAYED YESTERDAY",
        formatGameStat(hostOnlyEntry("Desktop"), now.minus(Duration.ofHours(20)).toEpochMilli(), now, zone),
    )

    private fun videoEntry(channel: String? = "Test Channel One", age: Duration = Duration.ofHours(3), tag: String? = null, usedAgo: Duration = age) =
        VideoShelfEntry(
            YouTubeVideo("v0000000001", ChannelId("UC0000000000000000000001"), channel, "Title", now.minus(age).toEpochMilli()),
            lastUsedAt = now.minus(usedAgo).toEpochMilli(),
            tag = tag,
        )

    @Test fun videoStat() = assertEquals("TEST CHANNEL ONE · 3 HRS AGO", formatVideoStat(videoEntry(), now, zone))
    @Test fun videoStatNew() = assertEquals("NEW · TEST CHANNEL ONE · 3 HRS AGO", formatVideoStat(videoEntry(tag = "NEW"), now, zone))
    @Test fun videoStatWithoutChannel() = assertEquals("NEW · 3 HRS AGO", formatVideoStat(videoEntry(channel = null, tag = "NEW"), now, zone))
    @Test fun videoStatUsesPublishedTime() =
        assertEquals("TEST CHANNEL ONE · 2 DAYS AGO", formatVideoStat(videoEntry(age = Duration.ofDays(2), usedAgo = Duration.ofMinutes(5)), now, zone))

    @Test fun undatedVideosUseTheLastInteraction() {
        val entry = videoEntry(channel = null)
        val undated = entry.copy(video = entry.video.copy(publishedAt = 0), source = VideoShelfEntry.Source.HISTORY)
        assertEquals("YOUTUBE · WATCHED 3 HRS AGO", formatVideoStat(undated, now, zone))
        assertEquals("YOUTUBE · OPENED 3 HRS AGO", formatVideoStat(undated.copy(source = VideoShelfEntry.Source.PREVIEW), now, zone))
    }
}
