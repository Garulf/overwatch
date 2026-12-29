package com.garulf.overwatch.ui

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val monthDay = DateTimeFormatter.ofPattern("MMM d", Locale.US)
private val monthDayYear = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

/** Stat-column date: "Today", "Yesterday", "Dec 7", "Dec 7, 2025" or "Never". */
fun formatStatDate(epochMs: Long?, now: Instant, zone: ZoneId): String {
    if (epochMs == null) return "Never"
    val date = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
    val today = now.atZone(zone).toLocalDate()
    return when {
        date == today -> "Today"
        date == today.minusDays(1) -> "Yesterday"
        date.year == today.year -> date.format(monthDay)
        else -> date.format(monthDayYear)
    }
}

private const val MINUTES_PER_HOUR = 60
private val MIN_TWO_WEEKS = BigDecimal("0.1")

fun hoursOf(minutes: Int): BigDecimal =
    BigDecimal(minutes).divide(BigDecimal(MINUTES_PER_HOUR), 1, RoundingMode.HALF_UP)

/** The shelf and Properties form of the last two weeks, never below 0.1. */
fun formatTwoWeeks(minutes: Int): String = "${hoursOf(minutes).max(MIN_TWO_WEEKS).toPlainString()} HRS"

const val NOT_PLAYED_YET = "NOT PLAYED YET"

/** The one relative-time text for shelf and Games stat lines: JUST NOW, 5 MIN AGO, YESTERDAY, 3 DAYS AGO, NOV 28, then NOV 28, 2025. */
fun relativeTime(then: Instant, now: Instant, zone: ZoneId): String = relativeTimeInSentence(then, now, zone).uppercase(Locale.US)

/** The same, as it reads in a sentence: just now, 5 min ago, yesterday, Nov 28. */
fun relativeTimeInSentence(then: Instant, now: Instant, zone: ZoneId): String {
    val elapsed = Duration.between(then, now)
    val thenDate = then.atZone(zone).toLocalDate()
    val sameYear = thenDate.year == now.atZone(zone).year
    return when {
        elapsed.toMinutes() < 1 -> "just now"
        elapsed.toMinutes() < 60 -> "${elapsed.toMinutes()} min ago"
        thenDate == now.atZone(zone).toLocalDate().minusDays(1) -> "yesterday"
        elapsed.toHours() < 24 -> elapsed.toHours().let { "$it ${if (it == 1L) "hr" else "hrs"} ago" }
        elapsed.toDays() < 7 -> "${elapsed.toDays()} days ago"
        else -> thenDate.format(if (sameYear) monthDay else monthDayYear)
    }
}

private val weekdayMonthDay = DateTimeFormatter.ofPattern("EEE, MMMM d", Locale.US)
private val weekdayMonthDayYear = DateTimeFormatter.ofPattern("EEE, MMMM d, yyyy", Locale.US)

/** Band-card date: "Today", "Yesterday", "Tue, December 8", then "Sun, March 2, 2025" outside this year. */
fun formatBandDate(epochMs: Long, now: Long, zone: ZoneId): String {
    val date = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return when {
        date == today -> "Today"
        date == today.minusDays(1) -> "Yesterday"
        date.year == today.year -> date.format(weekdayMonthDay)
        else -> date.format(weekdayMonthDayYear)
    }
}
