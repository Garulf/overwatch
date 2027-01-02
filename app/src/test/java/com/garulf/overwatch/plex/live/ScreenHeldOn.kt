package com.garulf.overwatch.plex.live

import android.app.Activity
import android.view.View
import android.view.ViewGroup

/** Whether something in this activity keeps the screensaver away. */
internal fun Activity.holdsScreenOn(): Boolean = window.decorView.holdsScreenOn()

private fun View.holdsScreenOn(): Boolean =
    keepScreenOn || (this is ViewGroup && (0 until childCount).any { getChildAt(it).holdsScreenOn() })
