package com.garulf.overwatch.shell

import com.garulf.overwatch.ui.sound.UiSound

/** The sound for a change in the shell: menus and the power menu first, then pages going in or out. */
fun shellSound(before: ShellState, after: ShellState): UiSound? {
    val wasMenu = before.overlay.isSideMenu()
    val isMenu = after.overlay.isSideMenu()
    val wasPower = before.overlay == Overlay.PowerMenu
    val isPower = after.overlay == Overlay.PowerMenu
    return when {
        isPower && !wasPower -> UiSound.SHOW_MODAL
        wasPower && !isPower -> UiSound.HIDE_MODAL
        isMenu && !wasMenu -> UiSound.OPEN_SIDE_MENU
        wasMenu && !isMenu -> UiSound.CLOSE_SIDE_MENU
        after.pages.size > before.pages.size -> UiSound.INTO_GAME_DETAIL
        after.pages.size < before.pages.size -> UiSound.OUT_OF_GAME_DETAIL
        else -> null
    }
}

private fun Overlay?.isSideMenu() = this == Overlay.Menu || this is Overlay.QuickAccess
