package com.garulf.overwatch.plex.ui

import android.app.Activity
import android.view.View

internal fun Activity.useRemoteInput() {
    val info = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(window.decorView)
    info.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(info, false)
}
