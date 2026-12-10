package com.garulf.overwatch.ui

import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class StatFormatTest {
    @Test
    fun dateReadsAsDayOrDate() {
        val now = Instant.parse("2026-12-09T15:00:00Z")
        fun at(text: String) = formatStatDate(Instant.parse(text).toEpochMilli(), now, ZoneOffset.UTC)
        assertEquals("Today", at("2026-12-09T01:00:00Z"))
        assertEquals("Yesterday", at("2026-12-08T23:00:00Z"))
        assertEquals("Dec 7", at("2026-12-07T10:00:00Z"))
        assertEquals("Mar 2, 2025", at("2025-03-02T10:00:00Z"))
        assertEquals("Never", formatStatDate(null, now, ZoneOffset.UTC))
    }
}
