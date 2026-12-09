package com.garulf.overwatch.backup

import com.garulf.overwatch.plex.PlexServerConfig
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
