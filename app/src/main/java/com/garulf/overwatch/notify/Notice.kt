package com.garulf.overwatch.notify

const val NEW_DOT_MS = 600_000L
const val OWN_EVENT_EXPIRY_MS = 172_800_000L
const val OWN_EVENT_CAP = 50

enum class NoticeFamily(val toasts: Boolean) { SYSTEM(true), APPS(true), GAME_HOST(false), BACKUP(false), UPDATES(true), DOORBELL(false) }

sealed interface NoticeTarget {
    data class SystemIntent(val key: String) : NoticeTarget
    data class OpenApp(val packageName: String) : NoticeTarget
    data object Doorbell : NoticeTarget
    data object Games : NoticeTarget
    data object Backup : NoticeTarget
    data object SoftwareUpdates : NoticeTarget
}

data class Notice(
    val key: String,
    val family: NoticeFamily,
    val title: String,
    val body: String?,
    val packageName: String?,
    val postedAt: Long,
    val firstSeenAt: Long?,
    val target: NoticeTarget,
)

data class OwnEvent(
    val family: NoticeFamily,
    val subject: String,
    val title: String,
    val body: String?,
    val target: NoticeTarget,
    val toast: Boolean = true,
) {
    val key: String get() = "${family.name.lowercase()}:$subject"
}

fun Notice.isNewAt(now: Long): Boolean = firstSeenAt?.let { now - it < NEW_DOT_MS } ?: true

fun interface NoticePoster {
    fun post(event: OwnEvent)

    companion object {
        val None = NoticePoster {}
    }
}
