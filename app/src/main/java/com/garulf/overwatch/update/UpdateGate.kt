package com.garulf.overwatch.update

data class TvState(
    val screenOn: Boolean,
    val systemUserForeground: Boolean,
    val overwatchVisible: Boolean,
    val playerOpen: Boolean = false,
)

enum class GateDecision { INSTALL, ASK, WAIT_FOR_SLEEP, WAIT_FOR_PLAYER }

fun decide(state: TvState): GateDecision = when {
    !state.screenOn -> GateDecision.INSTALL
    !state.systemUserForeground -> GateDecision.WAIT_FOR_SLEEP
    state.playerOpen -> GateDecision.WAIT_FOR_PLAYER
    state.overwatchVisible -> GateDecision.ASK
    else -> GateDecision.INSTALL
}
