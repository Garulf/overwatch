package com.garulf.overwatch.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.garulf.overwatch.ui.requestFocusIfAttached
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

internal const val UNLOCK_ROW = "Ask the owner to unlock"

internal fun Setting.requiresUnlock(unlocked: (SettingsCategory) -> Boolean): Boolean =
    when (this) {
        Setting.CHECKLIST, Setting.CONNECTIONS, Setting.VERSION,
        Setting.ME, Setting.ACTIVITY, Setting.PIN, Setting.PROFILE_NAME, Setting.AVATAR, Setting.ACCENT,
        Setting.UPDATES, Setting.INSTALL_ACCESS -> false
        else -> !unlocked(category)
    }

internal data class SettingsVisit(
    val category: SettingsCategory,
    val destination: Setting? = null,
    val returnRow: String? = null,
)

internal class SettingsNavigation(initial: SettingsCategory) {
    var visit by mutableStateOf(SettingsVisit(initial))
        private set
    private var history by mutableStateOf(emptyList<SettingsVisit>())
    val canGoBack get() = history.isNotEmpty()

    fun select(category: SettingsCategory) {
        history = emptyList()
        visit = SettingsVisit(category)
    }

    fun open(setting: Setting, from: String) {
        history = history + visit.copy(returnRow = from)
        visit = SettingsVisit(setting.category, destination = setting)
    }

    /** Puts focus back on [row] after something redrew the page around it. */
    fun returnTo(row: String) {
        visit = visit.copy(returnRow = row)
    }

    fun back() {
        visit = history.last()
        history = history.dropLast(1)
    }
}

internal val LocalOpenSetting = compositionLocalOf<(Setting, String) -> Unit> { { _, _ -> } }

internal val LocalSettingFocus = staticCompositionLocalOf<SettingFocus?> { null }

internal class SettingFocus(
    val title: String?,
    val expand: String? = null,
    val fallback: String? = null,
) {
    val direct = FocusRequester()
    val alternate = FocusRequester()
    var attached by mutableStateOf(false)

    suspend fun request(): Boolean {
        if (title == null) return false
        // Some controls only join the composition once their account or profile flow emits.
        if (!attached) withTimeoutOrNull(350) { snapshotFlow { attached }.first { it } }
        return (attached && direct.requestFocusIfAttached()) || alternate.requestFocusIfAttached()
    }
}

internal fun SettingsVisit.focus(locked: Boolean): SettingFocus? = when {
    returnRow != null -> SettingFocus(returnRow)
    destination == null -> null
    locked -> SettingFocus(UNLOCK_ROW)
    destination == Setting.CHECKLIST || destination == Setting.CONNECTIONS -> SettingFocus(null)
    else -> SettingFocus(destination.title, destination.expand, destination.fallback)
}

@Composable
internal fun Modifier.settingAnchor(title: String?): Modifier {
    if (title == null) return this
    val target = LocalSettingFocus.current ?: return this
    val rowTitle = if (title == "Resume remote buttons") Setting.REMOTE.title else title
    val requester = when (rowTitle) {
        target.title -> {
            DisposableEffect(target) {
                target.attached = true
                onDispose { target.attached = false }
            }
            target.direct
        }
        target.fallback -> target.alternate
        else -> return this
    }
    return focusRequester(requester)
}

@Composable
internal fun expandSetting(title: String) = LocalSettingFocus.current?.expand == title
