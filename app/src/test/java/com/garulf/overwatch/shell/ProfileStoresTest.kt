package com.garulf.overwatch.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.get
import androidx.lifecycle.viewmodel.CreationExtras
import com.garulf.overwatch.profile.ProfileId
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileStoresTest {
    private class Probe : ViewModel() {
        var cleared = false
        override fun onCleared() {
            cleared = true
        }
    }

    private val factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T = Probe() as T
    }

    private val owner = ProfileId("owner")
    private val testPerson = ProfileId("p00000001")

    private val activityStore = ViewModelStore()
    private val stores: ProfileStores = ViewModelProvider.create(activityStore)[ProfileStores::class]

    private fun probeIn(storeOwner: ViewModelStoreOwner) = ViewModelProvider.create(storeOwner, factory).get<Probe>()

    @Test
    fun sameProfileKeepsStore() {
        val first = stores.owner(owner)
        assertSame(first, stores.owner(owner))
        assertSame(probeIn(first), probeIn(stores.owner(owner)))
    }

    @Test
    fun switchClearsPreviousStore() {
        val probe = probeIn(stores.owner(owner))
        stores.owner(testPerson)
        stores.release(owner)
        assertTrue(probe.cleared)
    }

    @Test
    fun releaseOfCurrentKeepsStore() {
        val probe = probeIn(stores.owner(owner))
        stores.release(owner)
        assertFalse(probe.cleared)
        assertSame(probe, probeIn(stores.owner(owner)))
    }

    @Test
    fun enteringGuestClearsEvenTheCurrentStore() {
        val previous = probeIn(stores.owner(owner))
        stores.clearProfiles()
        assertTrue(previous.cleared)
        assertNotSame(previous, probeIn(stores.owner(owner)))
    }

    @Test
    fun onClearedClearsCurrentStore() {
        val probe = probeIn(stores.owner(testPerson))
        activityStore.clear()
        assertTrue(probe.cleared)
    }
}
