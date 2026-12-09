package com.garulf.overwatch.backup

import com.garulf.overwatch.plex.PlexServerConfig
import com.garulf.overwatch.plex.play.PlayDefaultEntry
import com.garulf.overwatch.plex.play.PlayOption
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
                ProfileSection("owner", emptyList(), listOf(PlayDefaultEntry("plex:7", PlayOption.FROM_START), PlayDefaultEntry("plex:8", PlayOption.RESUME))),
                ProfileSection("guest", emptyList(), listOf(PlayDefaultEntry("plex:2", PlayOption.PLEX_APP))),
            ),
        )
        assertEquals(3, summarize(backup).playDefaultCount)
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
}
