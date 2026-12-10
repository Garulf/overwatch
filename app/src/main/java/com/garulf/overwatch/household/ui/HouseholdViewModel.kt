package com.garulf.overwatch.household.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.household.HouseholdRepository
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.ui.STOP_SHARING_AFTER_MS
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.ZoneId

data class HouseholdUi(val rows: List<HouseholdRow>?, val partial: Boolean, val alone: Boolean)

class HouseholdViewModel(
    val profile: ProfileId,
    repository: HouseholdRepository,
    now: () -> Instant = Instant::now,
    zone: () -> ZoneId = ZoneId::systemDefault,
    compute: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    val state: StateFlow<HouseholdUi> = repository.state()
        .map { household ->
            val instant = now()
            val zoneId = zone()
            HouseholdUi(
                rows = household.cards.map { householdRow(it, it.profile.id.isOwner, instant, zoneId) },
                partial = household.partial,
                alone = household.cards.size < 2,
            )
        }
        .flowOn(compute)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_SHARING_AFTER_MS), HouseholdUi(null, false, false))

    class Factory(private val create: () -> HouseholdViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }
}
