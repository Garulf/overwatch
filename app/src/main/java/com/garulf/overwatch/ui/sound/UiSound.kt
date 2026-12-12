package com.garulf.overwatch.ui.sound

private const val NAVIGATION = 0
private const val ACTIVATION = 1
private const val CONTROL = 2
private const val TOAST_RANK = 3
private const val MENU_OR_MODAL = 4
private const val PAGE = 5
private const val LAUNCH = 6

/** Big Picture's gamepad UI sounds, ranked so the more specific sound wins an action. */
enum class UiSound(val file: String, internal val rank: Int) {
    BASIC_NAV("deck_ui_misc_10", NAVIGATION),
    FAILED_NAV("deck_ui_bumper_end_02", NAVIGATION),
    DEFAULT_OK("deck_ui_default_activation", ACTIVATION),
    CHANGE_TABS("deck_ui_tab_transition_01", CONTROL),
    TOGGLE_ON("deck_ui_switch_toggle_on", CONTROL),
    TOGGLE_OFF("deck_ui_switch_toggle_off", CONTROL),
    TOAST("deck_ui_toast", TOAST_RANK),
    SHOW_MODAL("deck_ui_show_modal", MENU_OR_MODAL),
    HIDE_MODAL("deck_ui_hide_modal", MENU_OR_MODAL),
    OPEN_SIDE_MENU("deck_ui_side_menu_fly_in", MENU_OR_MODAL),
    CLOSE_SIDE_MENU("deck_ui_side_menu_fly_out", MENU_OR_MODAL),
    INTO_GAME_DETAIL("deck_ui_into_game_detail", PAGE),
    OUT_OF_GAME_DETAIL("deck_ui_out_of_game_detail", PAGE),
    LAUNCH_GAME("deck_ui_launch_game", LAUNCH),
    ;

    val isNavigation: Boolean get() = rank == NAVIGATION

    val assetPath: String get() = "sfx/$file.ogg"
}

fun toggleSound(on: Boolean): UiSound = if (on) UiSound.TOGGLE_ON else UiSound.TOGGLE_OFF
