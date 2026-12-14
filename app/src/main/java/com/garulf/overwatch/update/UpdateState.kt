package com.garulf.overwatch.update

sealed interface UpdateState {
    data class UpToDate(val lastChecked: Long?) : UpdateState
    data object Checking : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val bytes: Long, val total: Long) : UpdateState
    data class Ready(val release: Release) : UpdateState
    data class Installing(val release: Release) : UpdateState
    data class RestartRequired(val release: Release) : UpdateState
    data class Failed(val error: UpdateError, val release: Release?) : UpdateState
}

val UpdateState.pending: Boolean
    get() = when (this) {
        is UpdateState.Available,
        is UpdateState.Downloading,
        is UpdateState.Ready,
        is UpdateState.Installing,
        is UpdateState.RestartRequired,
        -> true
        is UpdateState.UpToDate, UpdateState.Checking, is UpdateState.Failed -> false
    }
