package com.garulf.overwatch.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

private const val CHANGE_BUFFER = 8

class ShellViewModel(lowEffectsFlow: Flow<Boolean>) : ViewModel() {
    private val mutableState = MutableStateFlow(ShellState())
    val state: StateFlow<ShellState> = mutableState.asStateFlow()

    val lowEffects: StateFlow<Boolean> =
        lowEffectsFlow.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val mutableChanges = MutableSharedFlow<ShellChange>(extraBufferCapacity = CHANGE_BUFFER)
    val changes: SharedFlow<ShellChange> = mutableChanges.asSharedFlow()

    val recentRequests: Flow<Unit> = changes.filter { it.returnsToRecent() }.map {}

    fun dispatch(event: ShellEvent) {
        val before = mutableState.value
        val after = reduce(before, event)
        mutableState.value = after
        mutableChanges.tryEmit(ShellChange(before, event, after))
    }

    class Factory(private val lowEffects: Flow<Boolean>) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = ShellViewModel(lowEffects) as T
    }
}
