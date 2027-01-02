package com.garulf.overwatch.next.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester

/** Which card has focus, and the card each row goes back to. */
internal class NextRowsFocus(row: String? = null) {
    internal class Slot(var card: String? = null, var index: Int = 0, val list: LazyListState = LazyListState()) {
        val cards = HashMap<String, FocusRequester>()

        fun target(entries: List<CardEntry>): String? =
            card?.takeIf { remembered -> entries.any { it.key == remembered } }
                ?: entries.getOrNull(index.coerceIn(0, entries.lastIndex.coerceAtLeast(0)))?.key
    }

    private val slots = HashMap<String, Slot>()
    var row by mutableStateOf(row)
        private set
    var card by mutableStateOf<String?>(null)
        private set

    fun slot(row: String): Slot = slots.getOrPut(row) { Slot() }

    fun focused(row: CardRow<*>, index: Int) {
        val key = row.entries[index].key
        slot(row.key).let {
            it.card = key
            it.index = index
        }
        this.row = row.key
        card = key
    }

    fun rowIndex(rows: List<CardRow<*>>): Int = rows.indexOfFirst { it.key == row }.coerceAtLeast(0)

    fun <E : CardEntry> entry(rows: List<CardRow<E>>): E? {
        val current = rows.getOrNull(rowIndex(rows)) ?: return null
        val remembered = slot(current.key).target(current.entries)
        return current.entries.firstOrNull { it.key == card } ?: current.entries.firstOrNull { it.key == remembered }
    }

    /** The card focus lands on when it moves into [row], or null while that row has none on screen. */
    fun destination(row: CardRow<*>?): FocusRequester? {
        val slot = slot((row ?: return null).key)
        return slot.target(row.entries)?.let(slot.cards::get) ?: slot.cards.values.firstOrNull()
    }

    suspend fun startOver(row: String?) {
        val slot = slot(row ?: return)
        slot.card = null
        slot.index = 0
        this.row = row
        card = null
        slot.list.scrollToItem(0)
    }

    /** Opens [row] on [card] instead of its first one. */
    suspend fun startAt(row: CardRow<*>, card: String) {
        val index = row.entries.indexOfFirst { it.key == card }
        if (index < 0) return
        val slot = slot(row.key)
        slot.card = card
        slot.index = index
        slot.list.scrollToItem(index)
    }

    /** The row focus should move to before [next] replaces [shown], when the focused card is going away. */
    fun replacementRow(shown: List<CardRow<*>>, next: List<CardRow<*>>): String? {
        val current = shown.firstOrNull { it.key == row } ?: return null
        val kept = next.firstOrNull { it.key == row }
        if (kept != null) return kept.key.takeIf { kept.entries.none { it.key == card } }
        return (next.getOrNull(shown.indexOf(current)) ?: next.lastOrNull())?.key
    }

    /** The focused card when [next] puts it in another place of [row], where the list would scroll it out of sight. */
    fun movedCard(row: String, shown: List<CardRow<*>>, next: List<CardRow<*>>): String? {
        fun List<CardRow<*>>.place() = firstOrNull { it.key == row }?.entries?.indexOfFirst { it.key == card } ?: -1
        val to = next.place()
        return card?.takeIf { this.row == row && to >= 0 && to != shown.place() }
    }

    fun moveTo(row: String) {
        if (this.row == row) return
        this.row = row
        card = null
    }

    companion object {
        private const val FIELDS = 5

        val Saver = listSaver<NextRowsFocus, Any?>(
            save = { focus ->
                buildList {
                    add(focus.row)
                    focus.slots.forEach { (key, slot) ->
                        add(key)
                        add(slot.card)
                        add(slot.index)
                        add(slot.list.firstVisibleItemIndex)
                        add(slot.list.firstVisibleItemScrollOffset)
                    }
                }
            },
            restore = { saved ->
                NextRowsFocus(saved.first() as String?).apply {
                    saved.drop(1).chunked(FIELDS).forEach { (key, card, index, first, offset) ->
                        slots[key as String] = Slot(card as String?, index as Int, LazyListState(first as Int, offset as Int))
                    }
                }
            },
        )
    }
}

@Composable
internal fun rememberNextRowsFocus(): NextRowsFocus = rememberSaveable(saver = NextRowsFocus.Saver) { NextRowsFocus() }
