package com.garulf.overwatch.ui.split

import com.garulf.overwatch.ui.modal.ModalRow
import org.junit.Assert.assertEquals
import org.junit.Test

class SplitModelTest {
    private fun ui(default: String?, vararg rows: SplitRow<String, String>) =
        SplitButtonUi(label = "Play", tone = SplitTone.PLAY, default = default, rows = rows.toList())

    @Test
    fun pickRowsCheckDefault() {
        val rows = ui("b", SplitRow.Pick("a", "Steam Link"), SplitRow.Pick("b", "Moonlight", "TAG")).pickRows()
        assertEquals(
            listOf(ModalRow("a", "Steam Link", null, false), ModalRow("b", "Moonlight", "TAG", true)),
            rows,
        )
    }

    @Test
    fun actionGroupsSplitAtDividers() {
        val groups = ui(
            "p",
            SplitRow.Pick("p", "Pick"),
            SplitRow.Divider,
            SplitRow.Action("a", "A"),
            SplitRow.Action("b", "B"),
            SplitRow.Divider,
            SplitRow.Action("c", "C"),
        ).actionGroups()
        assertEquals(
            listOf(
                listOf(ModalRow("a", "A"), ModalRow("b", "B")),
                listOf(ModalRow("c", "C")),
            ),
            groups,
        )
    }

    @Test
    fun noActionsGivesNoGroups() {
        val groups = ui("p", SplitRow.Pick("p", "Pick"), SplitRow.Divider, SplitRow.Divider).actionGroups()
        assertEquals(emptyList<List<ModalRow<String>>>(), groups)
    }
}
