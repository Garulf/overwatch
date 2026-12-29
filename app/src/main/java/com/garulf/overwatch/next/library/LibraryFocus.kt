package com.garulf.overwatch.next.library

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import com.garulf.overwatch.ui.requestFocusIfAttached

/** The card a view was left on, and how far it was scrolled. */
internal class LibraryPlace(key: String? = null, var index: Int = 0, grid: LazyGridState = LazyGridState()) {
    var key by mutableStateOf(key)
        private set
    var grid by mutableStateOf(grid)
        private set

    fun moveTo(key: String, index: Int) {
        this.key = key
        this.index = index
    }

    fun indexIn(entries: List<LibraryEntry>): Int {
        val kept = entries.indexOfFirst { it.key == key }
        return if (kept >= 0) kept else index.coerceIn(0, entries.lastIndex.coerceAtLeast(0))
    }

    fun entryIn(entries: List<LibraryEntry>?): LibraryEntry? = entries?.getOrNull(indexIn(entries))

    fun startOver() {
        key = null
        index = 0
        grid = LazyGridState()
    }

    /** Keeps the card and drops the scroll position, for when the same titles are laid out another way. */
    fun rearrange() {
        grid = LazyGridState(index)
    }
}

internal class LibraryPlaces {
    private val places = HashMap<String, LibraryPlace>()

    fun at(view: LibraryView): LibraryPlace = places.getOrPut(view.key) { LibraryPlace() }

    companion object {
        private const val FIELDS = 5

        val Saver = listSaver<LibraryPlaces, Any?>(
            save = { saved ->
                saved.places.flatMap { (view, place) ->
                    listOf(view, place.key, place.index, place.grid.firstVisibleItemIndex, place.grid.firstVisibleItemScrollOffset)
                }
            },
            restore = { saved ->
                LibraryPlaces().apply {
                    saved.chunked(FIELDS).forEach { (view, key, index, first, offset) ->
                        places[view as String] = LibraryPlace(key as String?, index as Int, LazyGridState(first as Int, offset as Int))
                    }
                }
            },
        )
    }
}

/**
 * Focus inside the titles. [anchor] is an empty spot that holds it while there is no card to put it on;
 * [waiting] is true for as long as it does.
 */
internal class LibraryFocus {
    val anchor = FocusRequester()
    val cards = HashMap<String, FocusRequester>()
    var waiting by mutableStateOf(false)
    var card: String? = null

    fun request(entry: LibraryEntry?): Boolean = requestCard(entry) || anchor.requestFocusIfAttached()

    fun requestCard(entry: LibraryEntry?): Boolean = entry?.let { cards[it.key] }?.requestFocusIfAttached() == true
}
