package com.garulf.overwatch.backup

import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupSummaryTest {
    private val zone = ZoneId.of("America/Chicago")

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
