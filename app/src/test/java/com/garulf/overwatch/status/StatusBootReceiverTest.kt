package com.garulf.overwatch.status

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class StatusBootReceiverTest {
    private var reopened = 0

    private suspend fun run(replaced: Boolean, overlays: Boolean) =
        reopenAfterUpdate({ replaced }, { overlays }) { reopened++ }

    @Test fun reopensWhenAPersonStartedTheInstallAndOverlaysAreAllowed() = runTest {
        run(replaced = true, overlays = true)
        assertEquals(1, reopened)
    }

    @Test fun staysClosedWhenThePersonDidNotStartTheInstall() = runTest {
        run(replaced = false, overlays = true)
        assertEquals(0, reopened)
    }

    @Test fun staysClosedWithoutOverlayPermission() = runTest {
        run(replaced = true, overlays = false)
        assertEquals(0, reopened)
    }
}
