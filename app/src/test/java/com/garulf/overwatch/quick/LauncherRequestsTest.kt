package com.garulf.overwatch.quick

import com.garulf.overwatch.settings.ui.SettingsCategory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LauncherRequestsTest {
    @Test
    fun requestSentBeforeTheLauncherCollectsIsKept() = runBlocking {
        val requests = LauncherRequests()
        requests.send(LauncherRequest.QuickSettings)
        requests.send(LauncherRequest.Settings(SettingsCategory.DEVICE))
        assertEquals(
            listOf(LauncherRequest.QuickSettings, LauncherRequest.Settings(SettingsCategory.DEVICE)),
            requests.requests.take(2).toList(),
        )
    }

    @Test
    fun eachRequestIsHandledOnce() = runBlocking {
        val requests = LauncherRequests()
        requests.send(LauncherRequest.OpenNotice("key"))
        assertEquals(LauncherRequest.OpenNotice("key"), requests.requests.first())
        assertNull(withTimeoutOrNull(50) { requests.requests.first() })
    }
}
