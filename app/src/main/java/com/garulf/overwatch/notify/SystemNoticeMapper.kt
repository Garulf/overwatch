package com.garulf.overwatch.notify

import android.app.Notification
import android.service.notification.StatusBarNotification

private const val SKIPPED_FLAGS =
    Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE or Notification.FLAG_GROUP_SUMMARY

fun StatusBarNotification.toNoticeOrNull(ownPackage: String, labelOf: (String) -> String?): Notice? {
    if (packageName == ownPackage || isQuiet(notification)) return null
    val extras = notification.extras
    val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
    if (title.isNullOrEmpty()) return null
    val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT)
    return Notice(
        key = key,
        family = NoticeFamily.SYSTEM,
        title = title,
        body = text?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: labelOf(packageName),
        packageName = packageName,
        postedAt = postTime,
        firstSeenAt = null,
        target = NoticeTarget.SystemIntent(key),
    )
}

private fun isQuiet(notification: Notification): Boolean =
    notification.flags and SKIPPED_FLAGS != 0 ||
        notification.category == Notification.CATEGORY_TRANSPORT ||
        notification.extras.getString(Notification.EXTRA_TEMPLATE)?.endsWith("MediaStyle") == true
