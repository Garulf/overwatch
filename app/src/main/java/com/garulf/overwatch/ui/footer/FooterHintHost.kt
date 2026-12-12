package com.garulf.overwatch.ui.footer

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Declaration order is display order, left to right: Steam keeps Select and Back rightmost, Back last. */
enum class FooterButton { Search, HoldOk, Ok, Back }

/** A null [label] hides the button's hint from the layers below. */
@Immutable
data class FooterHint(val button: FooterButton, val label: String?) {
    companion object {
        fun ok(label: String) = FooterHint(FooterButton.Ok, label)
        fun back(label: String) = FooterHint(FooterButton.Back, label)
        fun search() = FooterHint(FooterButton.Search, "Search")
        fun hidden(button: FooterButton) = FooterHint(button, null)
    }
}

/** A higher level always covers a lower one, whatever order they were added in. */
enum class FooterLevel { Screen, Overlay, Modal }

val DefaultFooterHints = listOf(FooterHint.ok("Select"), FooterHint.back("Back"))

val BrowseFooterHints = listOf(FooterHint.search())

class FooterLayer(val level: FooterLevel, hints: List<FooterHint>) {
    var hints: List<FooterHint> by mutableStateOf(hints)

    internal var sequence = 0

    private var focusOwner: Any? by mutableStateOf(null)
    private var focusHints: List<FooterHint> by mutableStateOf(emptyList())

    /** Only the latest focus owner's hints apply, so a late [blur] from the element focus left is ignored. */
    fun focus(token: Any, hints: List<FooterHint>) {
        focusOwner = token
        focusHints = hints
    }

    fun blur(token: Any) {
        if (focusOwner != token) return
        focusOwner = null
        focusHints = emptyList()
    }

    internal fun entries(): List<FooterHint> = hints + focusHints
}

/** Resolves the footer: defaults, overridden by the top layer's hints, overridden by its focused element's. */
class FooterHintHost {
    private val layers = mutableStateListOf<FooterLayer>()
    private val barOwners = mutableStateListOf<Any>()
    private var nextSequence = 0

    val resolved: State<List<FooterHint>> = derivedStateOf { resolve(topLayer()?.entries().orEmpty()) }

    fun push(hints: List<FooterHint>, level: FooterLevel = FooterLevel.Screen): FooterLayer =
        FooterLayer(level, hints).also(::add)

    fun add(layer: FooterLayer) {
        layer.sequence = nextSequence++
        layers.add(layer)
    }

    fun remove(layer: FooterLayer) {
        layers.remove(layer)
    }

    /** A footer drawn in a dialog window claims the bar so the translucent bars of the windows under it never stack. */
    fun claimBar(owner: Any) {
        barOwners.add(owner)
    }

    fun releaseBar(owner: Any) {
        barOwners.remove(owner)
    }

    /** The newest claim draws; the shell's own footer, a null owner, draws only while nothing has claimed the bar. */
    fun drawsBar(owner: Any?): Boolean = barOwners.lastOrNull() == owner

    private fun topLayer(): FooterLayer? = layers.maxWithOrNull(compareBy<FooterLayer> { it.level }.thenBy { it.sequence })

    private fun resolve(entries: List<FooterHint>): List<FooterHint> {
        val byButton = DefaultFooterHints.associateBy { it.button }.toMutableMap()
        entries.forEach { byButton[it.button] = it }
        return byButton.values.filter { it.label != null }.sortedBy { it.button }
    }
}
