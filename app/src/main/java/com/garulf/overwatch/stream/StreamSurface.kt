package com.garulf.overwatch.stream

import android.content.Context
import android.view.SurfaceView

/** Holds focus while streaming, so it must not get the light tint Android draws over a focused view. */
internal fun streamSurfaceView(context: Context) = SurfaceView(context).apply {
    isFocusable = true
    defaultFocusHighlightEnabled = false
}
