package com.garulf.overwatch.next.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal interface CardEntry {
    val key: String
}

/** A heading with cards of one [shape] under it. */
internal interface CardRow<out E : CardEntry> {
    val key: String
    val heading: String
    val entries: List<E>
    val shape: NextShape
}

internal val ROW_HEADING_HEIGHT = 36.dp
internal val ROW_GAP = 12.dp

internal val CardRow<*>.height: Dp get() = ROW_HEADING_HEIGHT + shape.height + CARD_LABEL_HEIGHT

/** Where a row starts, measured from the top of the first one. */
internal fun rowTop(rows: List<CardRow<*>>, index: Int): Dp =
    rows.take(index).fold(0.dp) { top, row -> top + row.height + ROW_GAP }
