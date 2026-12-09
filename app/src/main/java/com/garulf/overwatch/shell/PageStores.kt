package com.garulf.overwatch.shell

import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner

/** One ViewModelStore per open page, cleared when the page leaves the stack. */
class PageStores {
    private val stores = HashMap<Page, ViewModelStore>()

    fun owner(page: Page): ViewModelStoreOwner {
        val store = stores.getOrPut(page) { ViewModelStore() }
        return object : ViewModelStoreOwner {
            override val viewModelStore = store
        }
    }

    fun retain(pages: List<Page>) {
        val gone = stores.keys - pages.toSet()
        gone.forEach { stores.remove(it)?.clear() }
    }
}
