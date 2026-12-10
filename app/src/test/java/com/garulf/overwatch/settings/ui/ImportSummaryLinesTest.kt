package com.garulf.overwatch.settings.ui

import com.garulf.overwatch.backup.BackupSummary
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportSummaryLinesTest {
    private fun summary(channels: Int = 0, people: List<String> = emptyList()) = BackupSummary(
        device = "tv",
        exportedAt = "2026-01-01T00:00:00Z",
        profileCount = 1,
        pinnedCount = 0,
        hiddenCount = 0,
        location = null,
        includesSecrets = false,
        plexServer = null,
        playDefaultCount = 0,
        gameHost = null,
        steamIdCount = 0,
        youtubeChannelCount = channels,
        people = people,
    )

    @Test
    fun youtubeChannelsLineOnlyWhenPresent() {
        assertTrue(summaryLines(summary(3), "Jan 1").contains("YouTube channels: 3"))
        assertFalse(summaryLines(summary(0), "Jan 1").any { it.startsWith("YouTube channels") })
    }

    @Test
    fun peopleLineOnlyForVersion5() {
        val lines = summaryLines(summary(people = listOf("Owner", "Test Person")), "Jan 1")
        assertTrue(lines.indexOf("People: Owner, Test Person") == lines.indexOf("1 profile") + 1)
        assertFalse(summaryLines(summary(), "Jan 1").any { it.startsWith("People") })
    }
}
