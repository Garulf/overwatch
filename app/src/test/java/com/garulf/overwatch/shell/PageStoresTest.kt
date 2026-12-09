package com.garulf.overwatch.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.get
import androidx.lifecycle.viewmodel.CreationExtras
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PageStoresTest {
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

    private fun PageStores.probe(page: Page) = ViewModelProvider.create(owner(page), factory).get<Probe>()

    @Test
    fun samePageKeepsItsStore() {
        val stores = PageStores()
        assertSame(stores.probe(Page.Details("9")), stores.probe(Page.Details("9")))
    }

    @Test
    fun poppedPageClearsItsViewModels() {
        val stores = PageStores()
        val kept = stores.probe(Page.Show("5"))
        val popped = stores.probe(Page.Details("9"))
        stores.retain(listOf(Page.Show("5")))
        assertTrue(popped.cleared)
        assertTrue(!kept.cleared)
    }

    @Test
    fun reopeningAfterPopGetsAFreshViewModel() {
        val stores = PageStores()
        val first = stores.probe(Page.Details("9"))
        stores.retain(emptyList())
        assertNotSame(first, stores.probe(Page.Details("9")))
    }
}
