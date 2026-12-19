package com.garulf.overwatch.settings.ui

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.garulf.overwatch.ui.formatStatDate
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.youtube.channelCountLabel
import com.garulf.overwatch.youtube.looksLikeHandle
import com.garulf.overwatch.youtube.play.YOUTUBE_NOT_INSTALLED_MESSAGE
import com.garulf.overwatch.youtube.parseChannelId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.garulf.overwatch.youtube.AddResult
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.ChannelInfo
import com.garulf.overwatch.youtube.YouTubeStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import java.time.Instant
import java.time.ZoneId

sealed interface ChannelEntryCheck {
    data class Valid(val id: ChannelId) : ChannelEntryCheck
    data class Invalid(val message: String) : ChannelEntryCheck
}

data class YouTubeActions(
    val status: Flow<YouTubeStatus>,
    val channels: Flow<List<ChannelInfo>>,
    val addChannel: suspend (String) -> String?,
    val removeChannel: (ChannelId) -> Unit,
    val refresh: () -> Unit,
    val youtubeInstalled: () -> Boolean,
    val share: ShareActions = ShareActions.Unavailable,
    val account: YouTubeAccountActions = YouTubeAccountActions.Unavailable,
    val tv: YouTubeTvActions? = null,
) {
    companion object {
        val Unavailable = YouTubeActions(
            status = MutableStateFlow(YouTubeStatus.NotSetUp),
            channels = flowOf(emptyList()),
            addChannel = { null },
            removeChannel = {},
            refresh = {},
            youtubeInstalled = { false },
        )
    }
}

private const val TAG = "YouTubePane"
private const val INVALID_ENTRY = "That isn't a channel ID or a youtube.com/channel/ link."
private const val HANDLE_ENTRY = "Handles like @name can't be looked up on the TV. Use the channel ID instead."
internal const val ADD_FAILED = "Couldn't add that channel."
private const val ALREADY_ADDED = "That channel is already added."
private const val CHANNEL_LIMIT = "This TV has 200 channels already. Remove one first."
private const val ENTRY_TITLE = "Channel ID or link"
private const val ENTRY_HINT =
    "A channel ID starts with UC and is 24 characters. On a computer, find it on the channel's page: About, Share channel, Copy channel ID."

internal fun checkChannelEntry(text: String): ChannelEntryCheck {
    val id = parseChannelId(text)
    return when {
        id != null -> ChannelEntryCheck.Valid(id)
        looksLikeHandle(text) -> ChannelEntryCheck.Invalid(HANDLE_ENTRY)
        else -> ChannelEntryCheck.Invalid(INVALID_ENTRY)
    }
}

internal fun addResultMessage(result: AddResult): String? = when {
    result.added == 1 -> null
    result.alreadyThere == 1 -> ALREADY_ADDED
    result.overLimit == 1 -> CHANNEL_LIMIT
    else -> null
}

internal fun youtubeSubtitle(status: YouTubeStatus, channelCount: Int): String = when (status) {
    YouTubeStatus.NotSetUp -> "Not set up"
    YouTubeStatus.Loading -> "Checking YouTube..."
    YouTubeStatus.Unreachable -> "YouTube unreachable"
    is YouTubeStatus.Ready -> {
        val count = channelCountLabel(channelCount)
        if (status.failing > 0) "$count · ${status.failing} couldn't be updated" else count
    }
}

internal fun channelSubtitle(info: ChannelInfo, now: Instant, zone: ZoneId): String =
    if (info.synced) "From YouTube subscriptions · ${updateSubtitle(info, now, zone)}" else updateSubtitle(info, now, zone)

private fun updateSubtitle(info: ChannelInfo, now: Instant, zone: ZoneId): String = when {
    info.lastAttemptAt == null -> "Not loaded yet"
    info.failing && info.lastSuccessAt == null -> "Couldn't load this channel"
    info.failing -> "Couldn't update. Showing what was saved."
    else -> "Updated ${formatStatDate(info.lastSuccessAt, now, zone)}"
}

@Composable
internal fun YouTubeIntegration(actions: YouTubeActions) {
    val status by actions.status.collectAsState(YouTubeStatus.Loading)
    val channels by actions.channels.collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    val initiallyExpanded = expandSetting("YouTube")
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    var entering by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<ChannelInfo?>(null) }
    var explainingSynced by remember { mutableStateOf(false) }
    var refocusAdd by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var refocusPhone by remember { mutableStateOf(false) }
    val phoneRow = remember { FocusRequester() }
    val addRow = remember { FocusRequester() }

    LaunchedEffect(refocusAdd) {
        if (!refocusAdd) return@LaunchedEffect
        withFrameNanos {}
        addRow.requestFocusIfAttached()
        refocusAdd = false
    }
    LaunchedEffect(refocusPhone) {
        if (!refocusPhone) return@LaunchedEffect
        withFrameNanos {}
        phoneRow.requestFocusIfAttached()
        refocusPhone = false
    }
    val close = {
        entering = false
        error = null
        refocusAdd = true
    }

    SettingRow(
        title = "YouTube",
        subtitle = youtubeSubtitle(status, channels.size),
        onClick = {
            expanded = !expanded
            if (!expanded) entering = false
        },
    )
    if (!expanded) return

    actions.tv?.let { YouTubeTvRows(it) }
    YouTubeAccountRows(actions.account)
    SettingRow(
        title = "Add channel",
        modifier = Modifier.focusRequester(addRow),
        onClick = {
            error = null
            entering = true
        },
    )
    if (entering) {
        TextEntryPanel(
            title = ENTRY_TITLE,
            initial = "",
            hint = ENTRY_HINT,
            error = error,
            onSubmit = { text ->
                scope.launch {
                    val message = addChannelOrLog(actions, text)
                    error = message
                    if (message == null) close()
                }
            },
            onClose = close,
        )
    }
    SettingRow(
        title = "Add channels from your phone",
        modifier = Modifier.focusRequester(phoneRow),
        onClick = { sharing = true },
    )
    if (sharing) {
        ShareOverNetworkScreen(
            actions = actions.share,
            includeSecrets = false,
            onClose = {
                sharing = false
                refocusPhone = true
            },
        )
    }
    SettingRow(title = "Refresh now", onClick = actions.refresh)
    val installed = remember(expanded) { actions.youtubeInstalled() }
    InfoRow(if (installed) "YouTube app: installed" else YOUTUBE_NOT_INSTALLED_MESSAGE)

    val now = remember(channels) { Instant.now() }
    val zone = remember { ZoneId.systemDefault() }
    val rows = remember(channels, now, zone) { channels.map { it to channelSubtitle(it, now, zone) } }
    rows.forEach { (info, subtitle) ->
        key(info.id.value) {
            SettingRow(
                title = info.title ?: info.id.value,
                subtitle = subtitle,
                onClick = { if (info.synced) explainingSynced = true else removing = info },
            )
        }
    }
    if (explainingSynced) SyncedChannelDialog(onClose = { explainingSynced = false })
    removing?.let { info ->
        ConfirmDialog(
            title = "Remove channel?",
            prompt = "${info.title ?: info.id.value} is taken off the channel list for this profile.",
            confirmLabel = "Remove",
            onConfirm = {
                removing = null
                refocusAdd = true
                actions.removeChannel(info.id)
            },
            onCancel = { removing = null },
        )
    }
}

internal suspend fun addChannelOrLog(actions: YouTubeActions, text: String): String? =
    try {
        actions.addChannel(text)
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Log.w(TAG, "Could not add the channel (${e::class.java.simpleName})")
        ADD_FAILED
    }
