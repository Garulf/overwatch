package com.garulf.overwatch.ui.split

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
)
