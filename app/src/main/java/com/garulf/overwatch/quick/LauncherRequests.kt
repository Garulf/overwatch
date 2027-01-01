package com.garulf.overwatch.quick

import com.garulf.overwatch.settings.ui.SettingsCategory
import com.garulf.overwatch.remote.Binding
import com.garulf.overwatch.shell.Page
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

sealed interface LauncherRequest {
    data object Switcher : LauncherRequest
    data object QuickSettings : LauncherRequest
    data object Menu : LauncherRequest
    data class Settings(val category: SettingsCategory) : LauncherRequest
    data class OpenNotice(val key: String) : LauncherRequest
    data class OpenPage(val page: Page) : LauncherRequest
}

internal data class RemoteShortcut(val binding: Binding) : LauncherRequest

/**
 * Requests from the Home key service to the launcher activity. They stay in this process, so no other app can send
 * them, and a request sent before the activity starts waits for it.
 */
class LauncherRequests {
    private val channel = Channel<LauncherRequest>(Channel.BUFFERED)
    val requests: Flow<LauncherRequest> = channel.receiveAsFlow()

    fun send(request: LauncherRequest) {
        channel.trySend(request)
    }
}
