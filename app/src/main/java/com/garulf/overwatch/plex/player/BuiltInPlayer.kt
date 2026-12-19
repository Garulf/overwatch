package com.garulf.overwatch.plex.player

import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class BuiltInState(
    val token: String,
    val profile: ProfileId,
    val ratingKey: String,
    val showKey: String?,
    val title: String,
    val durationMs: Long?,
    val positionMs: Long,
    val playing: Boolean,
    val buffering: Boolean,
    val speed: Float = 1f,
)

internal interface BuiltInControls {
    fun seek(positionMs: Long)
    fun stop()
}

/** What the in-app Plex player is showing, read in-process so it needs no notification access. */
internal class BuiltInPlayer {
    private val state = MutableStateFlow<BuiltInState?>(null)
    val current: StateFlow<BuiltInState?> = state.asStateFlow()

    @Volatile
    var controls: BuiltInControls? = null
        private set

    fun publish(state: BuiltInState?, controls: BuiltInControls?) {
        this.controls = controls
        this.state.value = state
    }
}
