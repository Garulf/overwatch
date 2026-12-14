package com.garulf.overwatch.update

data class TvState(
    val screenOn: Boolean,
    val systemUserForeground: Boolean,
    val overwatchVisible: Boolean,
)

enum class GateDecision { INSTALL, ASK, WAIT_FOR_SLEEP }

fun decide(state: TvState): GateDecision = when {
    !state.screenOn -> GateDecision.INSTALL
    !state.systemUserForeground -> GateDecision.WAIT_FOR_SLEEP
    state.overwatchVisible -> GateDecision.ASK
    else -> GateDecision.INSTALL
}
