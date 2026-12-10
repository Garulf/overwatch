package com.garulf.overwatch.backup

import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.plex.PlexServerConfig
import com.garulf.overwatch.plex.play.PlayDefaultEntry
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shelf.AppOrder
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupSummaryTest {
    private val zone = ZoneId.of("America/Chicago")

    @Test
    fun plexServerNamed() {
        val backup = BackupFile(
            2, "2026-01-01T00:00:00Z", "tv",
            LauncherSection(null, TemperatureUnit.CELSIUS, false, AppOrder.A_TO_Z),
            emptyList(),
            IntegrationsSection(PlexServerConfig("0123456789abcdef0123456789abcdef01234567", "Test Server", emptyList(), null)),
        )
        assertEquals("Test Server", summarize(backup).plexServer)
        assertNull(summarize(backup.copy(integrations = IntegrationsSection())).plexServer)
    }

    @Test
    fun playDefaultsCounted() {
        val backup = BackupFile(
            2, "2026-01-01T00:00:00Z", "tv",
            LauncherSection(null, TemperatureUnit.CELSIUS, false, AppOrder.A_TO_Z),
            listOf(
                ProfileSection("owner", emptyList(), listOf(PlayDefaultEntry("plex:7", "FROM_START"), PlayDefaultEntry("plex:8", "RESUME"))),
                ProfileSection("guest", emptyList(), listOf(PlayDefaultEntry("plex:2", "PLEX_APP"))),
            ),
        )
        assertEquals(3, summarize(backup).playDefaultCount)
    }

    @Test
    fun gameHostAndSteamIds() {
        val backup = BackupFile(
            3, "2026-01-01T00:00:00Z", "tv",
            LauncherSection(null, TemperatureUnit.CELSIUS, false, AppOrder.A_TO_Z),
            listOf(
                ProfileSection("owner", emptyList(), steamId = "76561198000000001"),
                ProfileSection("guest", emptyList(), steamId = "76561198000000002"),
                ProfileSection("kid", emptyList()),
            ),
            IntegrationsSection(gameHost = GameHostConfig("192.168.1.20", "testhost")),
        )
        assertEquals("testhost", summarize(backup).gameHost)
        assertEquals(2, summarize(backup).steamIdCount)
        assertEquals("192.168.1.20", summarize(backup.copy(integrations = IntegrationsSection(gameHost = GameHostConfig("192.168.1.20")))).gameHost)
        assertNull(summarize(backup.copy(integrations = IntegrationsSection())).gameHost)
    }

    @Test
    fun savedAtShownInLocalTime12h() {
        assertEquals("Dec 8, 6:05 PM", formatSavedAt("2026-12-09T00:05:00Z", zone, false, Locale.US))
    }

    @Test
    fun savedAtShownInLocalTime24h() {
        assertEquals("Dec 8, 18:05", formatSavedAt("2026-12-09T00:05:53.445860Z", zone, true, Locale.US))
    }

    @Test
    fun unparseableInstantFallsBackToRawText() {
        assertEquals("yesterday", formatSavedAt("yesterday", zone, false, Locale.US))
    }

    @Test
    fun youtubeChannelsCounted() {
        val backup = BackupFile(
            4, "2026-01-01T00:00:00Z", "tv",
            LauncherSection(null, TemperatureUnit.CELSIUS, false, AppOrder.A_TO_Z),
            listOf(
                ProfileSection("owner", emptyList(), youtubeChannels = listOf("UC0000000000000000000001", "UC0000000000000000000002")),
                ProfileSection("guest", emptyList(), youtubeChannels = listOf("UC0000000000000000000003")),
            ),
        )
        assertEquals(3, summarize(backup).youtubeChannelCount)
    }

    @Test
    fun youtubeChannelsCountWhatWouldImport() {
        val ids = (1..205).map { "UC" + it.toString().padStart(22, '0') }
        val backup = BackupFile(
            4, "2026-01-01T00:00:00Z", "tv",
            LauncherSection(null, TemperatureUnit.CELSIUS, false, AppOrder.A_TO_Z),
            listOf(ProfileSection("owner", emptyList(), youtubeChannels = ids + ids.first())),
        )
        assertEquals(200, summarize(backup).youtubeChannelCount)
    }

    private fun fiveWith(sections: List<ProfileSection>) = BackupFile(
        5, "2026-01-01T00:00:00Z", "tv",
        LauncherSection(null, TemperatureUnit.CELSIUS, false, AppOrder.A_TO_Z),
        sections,
    )

    @Test
    fun peopleListed() {
        val backup = fiveWith(
            listOf(
                ProfileSection("owner", emptyList(), name = "Owner"),
                ProfileSection("p00000001", emptyList(), name = "Test Person"),
            ),
        )
        assertEquals(listOf("Owner", "Test Person"), summarize(backup).people)
        assertEquals(emptyList<String>(), summarize(backup.copy(schemaVersion = 4)).people)
    }

    @Test
    fun peopleCountWhatWouldImport() {
        val sections = (1..7).map { ProfileSection("p0000000$it", emptyList(), name = "Name $it") } +
            ProfileSection("p00000001", emptyList(), name = "Duplicate") +
            ProfileSection("guest", emptyList(), name = "Guest")
        assertEquals(9, sections.size)
        val summary = summarize(fiveWith(sections))
        assertEquals(6, summary.profileCount)
        assertEquals(6, summary.people.size)
    }

    @Test
    fun countsSkipSectionsThatWouldNotImport() {
        val channel = "UC0000000000000000000001"
        val apps = listOf(AppPrefEntry("a", pinned = true, hidden = true, pinOrder = 0))
        val defaults = listOf(PlayDefaultEntry("plex:1", "RESUME"))
        val dropped = ProfileSection("guest", apps, defaults, steamId = "76561198000000001", youtubeChannels = listOf(channel), name = "Guest")
        val duplicate = ProfileSection("owner", apps, defaults, steamId = "76561198000000001", youtubeChannels = listOf(channel), name = "Again")
        val kept = ProfileSection("owner", apps, defaults, steamId = "76561198000000002", youtubeChannels = listOf(channel), name = "Owner")
        val summary = summarize(fiveWith(listOf(kept, dropped, duplicate)))
        assertEquals(1, summary.profileCount)
        assertEquals(1, summary.pinnedCount)
        assertEquals(1, summary.hiddenCount)
        assertEquals(1, summary.playDefaultCount)
        assertEquals(1, summary.steamIdCount)
        assertEquals(1, summary.youtubeChannelCount)
    }
}
