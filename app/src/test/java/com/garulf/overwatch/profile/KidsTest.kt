package com.garulf.overwatch.profile

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class KidsTest {
    @Test fun overnightWindowAndDailyReset() {
        val rules = KidsRules(start = 20, end = 6, minutes = 15)
        val now = LocalDateTime.of(2026, 12, 19, 23, 0)
        assertEquals(0L, rules.left(now.withHour(6)))
        val used = rules.tick(now, 900)
        assertEquals(0L, used.left(now))
        assertEquals(900L, used.left(now.plusHours(1)))
    }

    @Test fun extraTimeWorksOutsideTheScheduleAndExpires() {
        val now = LocalDateTime.of(2026, 12, 19, 22, 0)
        val extra = KidsRules().today(now).copy(bonus = 900)
        assertEquals(895L, extra.tick(now, 5).left(now))
        assertEquals(0L, extra.left(now.plusDays(1)))
    }
}
