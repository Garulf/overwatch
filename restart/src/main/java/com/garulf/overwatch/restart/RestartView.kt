package com.garulf.overwatch.restart

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView

class RestartView(context: Context) : FrameLayout(context) {
    private val orbit = ImageView(context).apply { setImageResource(R.drawable.restart_orbit) }
    private val spin = ObjectAnimator.ofFloat(orbit, View.ROTATION, 0f, 360f).apply {
        duration = 1600L
        interpolator = LinearInterpolator()
        repeatCount = ValueAnimator.INFINITE
    }

    init {
        addCentered(ImageView(context).apply { setImageResource(R.drawable.ic_restart) })
        addCentered(orbit)
        addCentered(TextView(context).apply {
            setText(R.string.restarting_overwatch)
            setTextColor(0xFFDFE3E6.toInt())
            textSize = 18f
            gravity = Gravity.CENTER
            translationY = 96f * resources.displayMetrics.density
        })
    }

    private fun addCentered(view: View) {
        addView(view, LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible && ValueAnimator.areAnimatorsEnabled()) spin.start() else spin.cancel()
    }
}
