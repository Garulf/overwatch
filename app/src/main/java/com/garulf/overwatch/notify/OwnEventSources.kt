package com.garulf.overwatch.notify

import com.garulf.overwatch.apps.PackageEvent
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.settings.ui.INVALID_MESSAGE
import com.garulf.overwatch.settings.ui.TOO_NEW_MESSAGE
import com.garulf.overwatch.update.UpdateError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull

private const val IMPORT_SUBJECT = "import"
private const val SOFTWARE_UPDATE_SUBJECT = "software"

fun packageNotices(events: Flow<PackageEvent>, launchableLabel: (String) -> String?): Flow<OwnEvent> = events.mapNotNull { event ->
    val label = launchableLabel(event.packageName) ?: return@mapNotNull null
    OwnEvent(
        family = NoticeFamily.APPS,
        subject = event.packageName,
        title = if (event.updated) "App updated" else "App installed",
        body = label,
        target = NoticeTarget.OpenApp(event.packageName),
    )
}

fun hostTransitionEvent(previous: HostState, current: HostState, hostName: String, hostId: String): OwnEvent? {
    val cameOnline = current is HostState.Awake && (previous == HostState.Asleep || previous == HostState.Waking)
    val wentOffline = current == HostState.Asleep && previous is HostState.Awake
    return when {
        cameOnline -> hostEvent(hostId, "$hostName is online", "Ready to stream.")
        wentOffline -> hostEvent(hostId, "$hostName is offline", null)
        else -> null
    }
}

private fun hostEvent(hostId: String, title: String, body: String?) =
    OwnEvent(NoticeFamily.GAME_HOST, hostId, title, body, NoticeTarget.Games)

fun hostNoticeId(config: GameHostConfig?): String = config?.uniqueId ?: config?.address.orEmpty()

fun wakeFailedEvent(hostName: String, hostId: String) = OwnEvent(
    family = NoticeFamily.GAME_HOST,
    subject = "wake:$hostId",
    title = "Couldn't wake $hostName",
    body = "Check its power and Wake-on-LAN.",
    target = NoticeTarget.Games,
)

fun importAppliedEvent() = importEvent("Backup imported", null)

fun importTooNewEvent() = importEvent("Can't import", TOO_NEW_MESSAGE)

fun importInvalidEvent() = importEvent("Can't import", INVALID_MESSAGE)

private fun importEvent(title: String, body: String?) =
    OwnEvent(NoticeFamily.BACKUP, IMPORT_SUBJECT, title, body, NoticeTarget.Backup)

fun updateAvailableEvent(version: String) = updateEvent("Update Available", "Overwatch $version is ready to install")

fun restartRequiredEvent() = updateEvent("Restart Required", "Please restart Overwatch", toast = false)

fun updatedEvent(version: String) = updateEvent("Overwatch updated", "Now on $version", toast = false)

fun updateFailedEvent(error: UpdateError) = updateEvent("Update failed", failureReason(error))

private fun failureReason(error: UpdateError): String = when (error) {
    UpdateError.NETWORK -> "Couldn't reach GitHub."
    UpdateError.RATE_LIMITED -> "GitHub is limiting requests. Try again later."
    UpdateError.DISK_FULL -> "Not enough free storage to download the update."
    UpdateError.VERIFY -> "The download didn't match its checksum."
    UpdateError.SIGNATURE -> "The update isn't signed with this TV's key."
    UpdateError.RESTART_SIGNATURE -> "Overwatch Restart doesn't match this TV's signing key."
    UpdateError.INSTALL -> "Android couldn't install the update."
}

private fun updateEvent(title: String, body: String, toast: Boolean = true) =
    OwnEvent(NoticeFamily.UPDATES, SOFTWARE_UPDATE_SUBJECT, title, body, NoticeTarget.SoftwareUpdates, toast)
