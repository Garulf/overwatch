package com.garulf.overwatch.ui.split

import com.garulf.overwatch.ui.modal.ModalRow

enum class SplitTone { PLAY, RESUME, NEUTRAL }

sealed interface SplitRow<out P, out A> {
    data class Pick<out P>(val option: P, val label: String, val tag: String? = null) : SplitRow<P, Nothing>
    data class Action<out A>(val action: A, val label: String, val tag: String? = null) : SplitRow<Nothing, A>
    data object Divider : SplitRow<Nothing, Nothing>
}

data class SplitButtonUi<P, A>(
    val label: String,
    val tone: SplitTone,
    val default: P?,
    val rows: List<SplitRow<P, A>>,
    val enabled: Boolean = true,
    val stoppable: Boolean = false,
)

fun <P, A> SplitButtonUi<P, A>.pickRows(): List<ModalRow<P>> =
    rows.filterIsInstance<SplitRow.Pick<P>>().map { ModalRow(it.option, it.label, it.tag, checked = it.option == default) }

fun <P, A> SplitButtonUi<P, A>.hasChoices(): Boolean = pickRows().size >= 2

fun <P, A> SplitButtonUi<P, A>.actionGroups(): List<List<ModalRow<A>>> {
    val groups = mutableListOf<MutableList<ModalRow<A>>>(mutableListOf())
    rows.forEach { row ->
        when (row) {
            is SplitRow.Action -> groups.last() += ModalRow(row.action, row.label, row.tag)
            SplitRow.Divider -> groups += mutableListOf<ModalRow<A>>()
            is SplitRow.Pick -> Unit
        }
    }
    return groups.filter { it.isNotEmpty() }
}
