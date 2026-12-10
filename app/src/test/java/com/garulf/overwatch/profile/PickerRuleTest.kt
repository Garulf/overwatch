package com.garulf.overwatch.profile

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PickerRuleTest {
    private val now = 10_000_000L
    private val asleep = WakeMarks(screenOffAt = now - 1_800_000, bootCount = 5)

    @Test
    fun oneProfileNever() {
        PickerRule.entries.forEach { assertFalse(shouldShowPicker(it, 1, asleep, bootCount = 6, now = now)) }
    }

    @Test
    fun onDemandNever() {
        assertFalse(shouldShowPicker(PickerRule.ON_DEMAND, 3, asleep, bootCount = 6, now = now))
    }

    @Test
    fun bootChangeShows() {
        val booted = WakeMarks(screenOffAt = null, bootCount = 5)
        assertTrue(shouldShowPicker(PickerRule.AFTER_30_MIN, 2, booted, bootCount = 6, now = now))
        assertFalse(shouldShowPicker(PickerRule.AFTER_30_MIN, 2, booted, bootCount = 5, now = now))
    }

    @Test
    fun firstRunDoesNotShow() {
        PickerRule.entries.forEach {
            assertFalse(shouldShowPicker(it, 3, WakeMarks(null, null), bootCount = 6, now = now))
        }
    }

    @Test
    fun thirtyMinutes() {
        val almost = WakeMarks(screenOffAt = now - 1_799_999, bootCount = 5)
        assertFalse(shouldShowPicker(PickerRule.AFTER_30_MIN, 2, almost, bootCount = 5, now = now))
        assertTrue(shouldShowPicker(PickerRule.AFTER_30_MIN, 2, asleep, bootCount = 5, now = now))
    }

    @Test
    fun everyWakeAnyOff() {
        val brief = WakeMarks(screenOffAt = now, bootCount = 5)
        assertTrue(shouldShowPicker(PickerRule.EVERY_WAKE, 2, brief, bootCount = 5, now = now))
    }
}
