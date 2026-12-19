package com.garulf.overwatch.shell

import com.garulf.overwatch.ui.sound.UiSound

data class ShellChange(val before: ShellState, val event: ShellEvent, val after: ShellState)

fun shellSound(change: ShellChange): UiSound? = when (change.event) {
    ShellEvent.HomeIntent, ShellEvent.ProfileSwitched -> null
    else -> shellSound(change.before, change.after)
}

private fun shellSound(before: ShellState, after: ShellState): UiSound? {
    val wasMenu = before.overlay.isSideMenu()
    val isMenu = after.overlay.isSideMenu()
    val wasPower = before.overlay == Overlay.PowerMenu
    val isPower = after.overlay == Overlay.PowerMenu
    return when {
        isPower && !wasPower -> UiSound.SHOW_MODAL
        wasPower && !isPower -> UiSound.HIDE_MODAL
        isMenu && !wasMenu -> UiSound.OPEN_SIDE_MENU
        wasMenu && !isMenu -> UiSound.CLOSE_SIDE_MENU
        before.overlay == Overlay.Search && after.searchRoot != null -> UiSound.INTO_GAME_DETAIL
        after.overlay == Overlay.Search && before.searchRoot != null -> UiSound.OUT_OF_GAME_DETAIL
        after.pages.size > before.pages.size -> UiSound.INTO_GAME_DETAIL
        after.pages.size < before.pages.size -> UiSound.OUT_OF_GAME_DETAIL
        else -> null
    }
}

private fun Overlay?.isSideMenu() = this == Overlay.Menu || this is Overlay.QuickAccess
