package com.garulf.overwatch.next.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec

/** Lists scroll only as far as it takes to keep the focused item inside these margins. */
@OptIn(ExperimentalFoundationApi::class)
internal class MarginSpec(private val start: Float, private val end: Float = start) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val overflow = offset + size - (containerSize - end)
        return when {
            offset < start -> offset - start
            overflow > 0f -> overflow
            else -> 0f
        }
    }
}
