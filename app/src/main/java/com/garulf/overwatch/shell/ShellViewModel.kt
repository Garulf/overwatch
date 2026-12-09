package com.garulf.overwatch.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn

class ShellViewModel(lowEffectsFlow: Flow<Boolean>) : ViewModel() {
    private val mutableState = MutableStateFlow(ShellState())
    val state: StateFlow<ShellState> = mutableState.asStateFlow()

    val lowEffects: StateFlow<Boolean> =
        lowEffectsFlow.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun dispatch(event: ShellEvent) {
        mutableState.value = reduce(mutableState.value, event)
    }

    class Factory(private val lowEffects: Flow<Boolean>) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = ShellViewModel(lowEffects) as T
    }
}
