package com.garulf.overwatch.notify

import com.garulf.overwatch.home.APP_NOT_INSTALLED_MESSAGE
import com.garulf.overwatch.shelf.IntentStarter

const val NOTICE_NO_ACTION_MESSAGE = "That notification has nothing to open."

fun OpenResult.message(): String? = when (this) {
    OpenResult.OPENED -> null
    OpenResult.GONE -> NOTICE_GONE_MESSAGE
    OpenResult.NO_ACTION -> NOTICE_NO_ACTION_MESSAGE
}

fun openUnlistedApp(starter: IntentStarter, packageName: String): String? =
    if (starter.start(packageName)) null else APP_NOT_INSTALLED_MESSAGE
