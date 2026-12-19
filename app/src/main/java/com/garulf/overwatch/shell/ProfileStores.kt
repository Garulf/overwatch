package com.garulf.overwatch.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import com.garulf.overwatch.profile.ProfileId

/**
 * One ViewModelStore per profile, held by the activity so a recreation keeps the active profile's view models.
 * A profile's store is cleared when its content is released after another profile took over.
 */
class ProfileStores : ViewModel() {
    private val owners = HashMap<ProfileId, ViewModelStoreOwner>()
    private var current: ProfileId? = null

    fun owner(profile: ProfileId): ViewModelStoreOwner {
        current = profile
        return owners.getOrPut(profile) { StoreOwner() }
    }

    fun release(profile: ProfileId) {
        if (profile == current) return
        owners.remove(profile)?.viewModelStore?.clear()
    }

    override fun onCleared() = clearProfiles()

    internal fun clearProfiles() {
        current = null
        owners.values.forEach { it.viewModelStore.clear() }
        owners.clear()
    }

    private class StoreOwner : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()
    }
}
