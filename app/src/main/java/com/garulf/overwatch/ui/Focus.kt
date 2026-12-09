package com.garulf.overwatch.ui

import androidx.compose.ui.focus.FocusRequester

fun FocusRequester.requestFocusIfAttached(): Boolean =
    try {
        requestFocus()
    } catch (_: IllegalStateException) {
        false
    }
