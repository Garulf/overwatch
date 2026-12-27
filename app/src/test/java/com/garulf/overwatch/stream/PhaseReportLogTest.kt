package com.garulf.overwatch.stream

import com.limelight.binding.video.PhaseReportLog
import com.limelight.binding.video.PhaseReportLog.Outcome
import org.junit.Assert.assertEquals
import org.junit.Test

class PhaseReportLogTest {
    private val lines = mutableListOf<String>()
    private val log = PhaseReportLog(lines::add)

    @Test
    fun `says once that reports started`() {
        repeat(3) { log.record(Outcome.SENT) }
        assertEquals(listOf("Frame timing reports to the PC (0x5530): started"), lines)
    }

    @Test
    fun `says once per reason why a report was not sent`() {
        listOf(Outcome.UNSTEADY, Outcome.SENT, Outcome.UNSTEADY, Outcome.SENT, Outcome.NOT_TAKEN).forEach(log::record)
        assertEquals(
            listOf(
                "Frame timing reports to the PC (0x5530): held back, frames are too irregular",
                "Frame timing reports to the PC (0x5530): started",
                "Frame timing reports to the PC (0x5530): not sent, the PC does not take them",
            ),
            lines,
        )
    }

    @Test
    fun `sums up at the end what happened to each report`() {
        listOf(Outcome.SENT, Outcome.UNSTEADY, Outcome.SENT).forEach(log::record)
        lines.clear()
        log.finish()
        assertEquals(listOf("Frame timing reports to the PC (0x5530) in total: SENT 2, UNSTEADY 1"), lines)
    }

    @Test
    fun `has no total without reports`() {
        log.finish()
        assertEquals(emptyList<String>(), lines)
    }
}
