package com.garulf.overwatch.youtube.play

import android.content.Intent
import android.net.Uri
import com.garulf.overwatch.shelf.startedWithoutError

class AndroidVideoStarter(private val startActivity: (Intent) -> Unit) : VideoStarter {
    override fun start(url: String): VideoStart = when {
        startedWithoutError { startActivity(appIntent(url)) } -> VideoStart.APP
        startedWithoutError { startActivity(anyHandlerIntent(url)) } -> VideoStart.OTHER_HANDLER
        else -> VideoStart.NONE
    }

    private fun appIntent(url: String) = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        .setPackage(YOUTUBE_TV_PACKAGE)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun anyHandlerIntent(url: String) = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        .addCategory(Intent.CATEGORY_BROWSABLE)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
