package com.garulf.overwatch.shelf

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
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
}
