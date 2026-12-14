package com.garulf.overwatch.web

import org.junit.Assert.assertEquals
import org.junit.Test

class WebRunRuleTest {
    private data class Row(val enabled: Boolean, val pairedCount: Int, val rowOpen: Boolean, val runs: Boolean)

    private val table = listOf(
        Row(enabled = false, pairedCount = 0, rowOpen = false, runs = false),
        Row(enabled = false, pairedCount = 0, rowOpen = true, runs = false),
        Row(enabled = false, pairedCount = 2, rowOpen = false, runs = false),
        Row(enabled = false, pairedCount = 2, rowOpen = true, runs = false),
        Row(enabled = true, pairedCount = 0, rowOpen = false, runs = false),
        Row(enabled = true, pairedCount = 0, rowOpen = true, runs = true),
        Row(enabled = true, pairedCount = 2, rowOpen = false, runs = true),
        Row(enabled = true, pairedCount = 2, rowOpen = true, runs = true),
    )

    @Test
    fun runsOnlyWhenEnabledAndAPhoneIsPairedOrTheRowIsOpen() {
        table.forEach { row ->
            assertEquals(row.toString(), row.runs, shouldRun(row.enabled, row.pairedCount, row.rowOpen))
        }
    }
}
