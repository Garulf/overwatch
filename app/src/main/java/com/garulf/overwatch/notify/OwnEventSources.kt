package com.garulf.overwatch.notify

import com.garulf.overwatch.apps.PackageEvent
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.settings.ui.INVALID_MESSAGE
import com.garulf.overwatch.settings.ui.TOO_NEW_MESSAGE
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapNotNull

private const val IMPORT_SUBJECT = "import"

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

fun hostNotices(state: Flow<HostState>, hostName: () -> String, hostId: () -> String): Flow<OwnEvent> = flow {
    var previous: HostState? = null
    state.collect { current ->
        when (current) {
            HostState.Checking -> Unit
            HostState.NotSetUp -> {
                previous = null
            }
            else -> {
                hostChange(previous, current, hostName, hostId)?.let { emit(it) }
                previous = current
            }
        }
    }
}

private fun hostChange(previous: HostState?, current: HostState, hostName: () -> String, hostId: () -> String): OwnEvent? {
    val cameOnline = current is HostState.Awake && (previous == HostState.Asleep || previous == HostState.Waking)
    val wentOffline = current == HostState.Asleep && previous is HostState.Awake
    return when {
        cameOnline -> hostEvent(hostId(), "${hostName()} is online", "Ready to stream.")
        wentOffline -> hostEvent(hostId(), "${hostName()} is offline", null)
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
